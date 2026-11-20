package com.axportal.ask;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 질문에 개인정보 패턴이 있는지 본다(명세 ASK01).
 *
 * 범위를 좁게 잡았다. 주민등록번호(외국인등록번호 포함), 휴대전화번호, 이메일, 카드번호다. 걸리면 질문을
 * 저장하지 않으므로 넓게 잡을수록 정상 질문이 막힌다. 주민등록번호는 생년월일 형식을,
 * 카드번호는 Luhn 검사를 더해 숫자가 우연히 맞는 경우를 거른다.
 *
 * 걸린 값은 어디에도 남기지 않는다. 여기서는 걸렸는지만 알려 준다.
 */
@Component
public class PersonalDataDetector {

    private static final Pattern RESIDENT_NUMBER = Pattern.compile(
            "(?<!\\d)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])[-\\s]?[1-8]\\d{6}(?!\\d)");

    private static final Pattern MOBILE_PHONE = Pattern.compile(
            "(?<!\\d)01[016789][-.\\s]?\\d{3,4}[-.\\s]?\\d{4}(?!\\d)");

    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private static final Pattern CARD_NUMBER = Pattern.compile(
            "(?<!\\d)(?:\\d{4}[-\\s]?){3}\\d{4}(?!\\d)");

    public boolean containsPersonalData(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return RESIDENT_NUMBER.matcher(text).find()
                || MOBILE_PHONE.matcher(text).find()
                || EMAIL.matcher(text).find()
                || containsCardNumber(text);
    }

    private boolean containsCardNumber(String text) {
        var matcher = CARD_NUMBER.matcher(text);
        while (matcher.find()) {
            String digits = matcher.group().replaceAll("[^0-9]", "");
            if (passesLuhn(digits)) {
                return true;
            }
        }
        return false;
    }

    private boolean passesLuhn(String digits) {
        int sum = 0;
        boolean doubled = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = digits.charAt(i) - '0';
            if (doubled) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            doubled = !doubled;
        }
        return sum % 10 == 0;
    }
}