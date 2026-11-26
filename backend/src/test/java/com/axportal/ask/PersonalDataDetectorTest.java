package com.axportal.ask;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PersonalDataDetectorTest {

    private final PersonalDataDetector detector = new PersonalDataDetector();

    @Test
    @DisplayName("전각 숫자와 전각 기호로 쓴 휴대전화번호도 감지한다")
    void 전각_숫자를_감지한다() {
        String text = "연락처는 ０１０－１２３４－５６７８ 입니다";

        assertThat(detector.containsPersonalData(text)).isTrue();
        assertThat(detector.mask(text)).doesNotContainPattern("[0-9０-９]");
    }

    @Test
    @DisplayName("+82 국가번호가 붙은 휴대전화번호를 감지한다")
    void 국가번호가_붙은_번호를_감지한다() {
        assertThat(detector.containsPersonalData("전화는 +82 10-1234-5678 입니다")).isTrue();
        assertThat(detector.containsPersonalData("전화는 +82 010-1234-5678 입니다")).isTrue();
    }

    @Test
    @DisplayName("구분자 앞뒤에 공백이 있거나 점으로 나눈 휴대전화번호를 감지한다")
    void 구분자_공백과_점을_감지한다() {
        assertThat(detector.containsPersonalData("010 - 1234 - 5678")).isTrue();
        assertThat(detector.containsPersonalData("010.1234.5678")).isTrue();
        assertThat(detector.containsPersonalData("010 1234 5678")).isTrue();
    }

    @Test
    @DisplayName("하이픈 없는 주민등록번호를 감지한다")
    void 하이픈_없는_주민등록번호를_감지한다() {
        assertThat(detector.containsPersonalData("9001011234567")).isTrue();
        assertThat(detector.containsPersonalData("900101 1234567")).isTrue();
        assertThat(detector.containsPersonalData("９００１０１１２３４５６７")).isTrue();
    }

    @Test
    @DisplayName("카드번호는 Luhn 검사를 통과할 때만 감지한다")
    void 카드번호는_Luhn을_통과할_때만_감지한다() {
        assertThat(detector.containsPersonalData("카드 4111 1111 1111 1111")).isTrue();
        assertThat(detector.containsPersonalData("번호 1234 5678 9012 3456")).isFalse();
    }

    @Test
    @DisplayName("개인정보 부분만 같은 길이의 별표로 가린다")
    void 개인정보_부분만_가린다() {
        assertThat(detector.mask("번호는 010-1234-5678이야"))
                .isEqualTo("번호는 " + "*".repeat(13) + "이야");

        String email = "user@example.com";
        assertThat(detector.mask("메일은 " + email + " 입니다"))
                .isEqualTo("메일은 " + "*".repeat(email.length()) + " 입니다");
    }

    @Test
    @DisplayName("개인정보가 없는 질문은 그대로 둔다")
    void 개인정보가_없으면_그대로다() {
        String text = "수강 신청은 2026-03-02부터 2026-06-30까지인가요?";

        assertThat(detector.containsPersonalData(text)).isFalse();
        assertThat(detector.mask(text)).isEqualTo(text);
    }
}
