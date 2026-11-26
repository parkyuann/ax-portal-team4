package com.axportal.ask;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AskAnswerThreshold {

    public static final String SETTING_KEY = "ask_answer_threshold";

    private final JdbcClient jdbc;

    @Value("${app.ask.answer-threshold:0.8}")
    private double defaultThreshold;

    public Setting current() {
        return jdbc.sql("""
                    SELECT setting_value, version FROM settings WHERE setting_key = :key
                    """
                ).param("key", SETTING_KEY)
                .query((rs, rowNum) -> {
                    String value = rs.getString("setting_value");
                    double threshold = isValid(value) ? new BigDecimal(value).doubleValue() : defaultThreshold;
                    return new Setting(threshold, rs.getInt("version"));
                })
                .optional()
                .orElseGet(() -> new Setting(defaultThreshold, 0));
    }

    @Transactional
    public Setting save(Long actorId, BigDecimal threshold, int version) {
        int changed;
        if (version == 0) {
            changed = jdbc.sql("""
                    INSERT INTO settings (setting_key, setting_value, updated_by)
                    VALUES (:key, :value, :actor)
                    ON CONFLICT (setting_key) DO NOTHING
                    """)
                    .param("key", SETTING_KEY).param("value", threshold.toPlainString())
                    .param("actor", actorId).update();
        } else {
            changed = jdbc.sql("""
                    UPDATE settings SET setting_value = :value, version = version + 1,
                        updated_by = :actor, updated_at = now()
                    WHERE setting_key = :key AND version = :version
                    """)
                    .param("key", SETTING_KEY).param("value", threshold.toPlainString())
                    .param("actor", actorId).param("version", version).update();
        }
        if (changed != 1) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
        return current();
    }

    public static boolean isValid(String value) {
        try {
            BigDecimal threshold = new BigDecimal(value);
            return threshold.scale() <= 6 && threshold.signum() >= 0 && threshold.compareTo(BigDecimal.ONE) <= 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public record Setting(double answerThreshold, int version) {
    }
}
