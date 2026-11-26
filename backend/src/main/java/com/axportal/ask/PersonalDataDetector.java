package com.axportal.ask;

import java.text.Normalizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 질문에 개인정보 패턴이 있는지 보고, 있으면 가린 문자열을 만든다(명세 ASK01).
 *
 * 범위를 좁게 잡았다. 주민등록번호(외국인등록번호 포함), 휴대전화번호, 이메일, 카드번호다. 걸린
 * 질문에는 답하지 않으므로 넓게 잡을수록 정상 질문이 막힌다. 주민등록번호는 생년월일 형식을,
 * 카드번호는 Luhn 검사를 더해 숫자가 우연히 맞는 경우를 거른다.
 *
 * 질문은 NFKC로 정규화한 뒤 본다. 전각 숫자·기호로 쓴 값도 같은 패턴으로 잡기 위해서다.
 * 걸린 값은 {@link #mask}가 같은 길이의 '*'로 바꾼 문자열만 남기고, 원문은 어디에도 남기지 않는다.
 * 감지와 가리기는 같은 패턴을 쓰므로 서로 어긋나지 않는다.
 */
@Component
public class PersonalDataDetector {

    /** 구분자는 앞뒤 공백을 포함해 최대 3자까지 본다(예: "010 - 1234 - 5678"). */
    private static final String SEP = "[-.\\s]{0,3}";

    private static final Pattern RESIDENT_NUMBER = Pattern.compile(
            "(?<!\\d)\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])[-\\s]{0,3}[1-8]\\d{6}(?!\\d)");

    private static final Pattern MOBILE_PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+82" + SEP + "0?|0)1[016789]" + SEP + "\\d{3,4}" + SEP + "\\d{4}(?!\\d)");

    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private static final Pattern CARD_NUMBER = Pattern.compile(
            "(?<!\\d)(?:\\d{4}[-\\s]?){3}\\d{4}(?!\\d)");

    public boolean containsPersonalData(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        String normalized = normalize(text);
        return !mask(normalized).equals(normalized);
    }

    /**
     * NFKC로 정규화한 질문에서 개인정보로 본 부분을 같은 길이의 '*'로 바꿔 돌려준다.
     * 정규화로 길이가 달라질 수 있으므로 저장할 때는 길이 제한을 따로 본다.
     */
    public String mask(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String masked = normalize(text);
        masked = replaceMatches(RESIDENT_NUMBER, masked, false);
        masked = replaceMatches(MOBILE_PHONE, masked, false);
        masked = replaceMatches(EMAIL, masked, false);
        return replaceMatches(CARD_NUMBER, masked, true);
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC);
    }

    private static String replaceMatches(Pattern pattern, String text, boolean luhn) {
        Matcher matcher = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            String hit = matcher.group();
            if (luhn && !passesLuhn(hit.replaceAll("[^0-9]", ""))) {
                continue;
            }
            out.append(text, last, matcher.start()).append("*".repeat(hit.length()));
            last = matcher.end();
        }
        return out.append(text, last, text.length()).toString();
    }

    private static boolean passesLuhn(String digits) {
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
