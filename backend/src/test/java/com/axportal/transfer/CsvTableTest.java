package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class CsvTableTest {

    @Test
    void BOM과_헤더_데이터를_읽는다() {
        CsvTable.Table table = CsvTable.parse("\uFEFFa,b,c\n1,2,3\n4,5,6\n");

        assertThat(table.columns()).containsExactly("a", "b", "c");
        assertThat(table.records()).containsExactly(
                List.of("1", "2", "3"), List.of("4", "5", "6"));
        assertThat(table.get(table.records().get(1), "b")).isEqualTo("5");
    }

    @Test
    void 따옴표_칸은_쉼표와_줄바꿈과_이중_따옴표를_담는다() {
        CsvTable.Table table = CsvTable.parse("a,b\n\"x,y\",\"줄1\n줄2\"\n\"say \"\"hi\"\"\",z\n");

        assertThat(table.records().get(0)).containsExactly("x,y", "줄1\n줄2");
        assertThat(table.records().get(1)).containsExactly("say \"hi\"", "z");
    }

    @Test
    void CRLF와_LF와_CR_줄바꿈을_모두_받는다() {
        CsvTable.Table table = CsvTable.parse("a,b\r\n1,2\n3,4\r5,6");

        assertThat(table.records()).hasSize(3);
        assertThat(table.records().get(2)).containsExactly("5", "6");
    }

    @Test
    void 빈_줄은_건너뛰고_쉼표만_있는_행은_남긴다() {
        CsvTable.Table table = CsvTable.parse("a,b\n\n1,2\n\n,\n");

        assertThat(table.records()).containsExactly(List.of("1", "2"), List.of("", ""));
    }

    @Test
    void 칸_앞뒤_공백은_제거한다() {
        CsvTable.Table table = CsvTable.parse("a , b\n 1 ,\"2\"\n");

        assertThat(table.columns()).containsExactly("a", "b");
        assertThat(table.records().get(0)).containsExactly("1", "2");
    }

    @Test
    void 마지막_줄에_줄바꿈이_없어도_읽는다() {
        CsvTable.Table table = CsvTable.parse("a,b\n1,");

        assertThat(table.records()).containsExactly(List.of("1", ""));
    }

    @Test
    void 비어_있으면_거부한다() {
        assertThatThrownBy(() -> CsvTable.parse("")).isInstanceOf(CsvFormatException.class);
        assertThatThrownBy(() -> CsvTable.parse("\n\n")).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void 닫히지_않은_따옴표를_거부한다() {
        assertThatThrownBy(() -> CsvTable.parse("a,b\n\"1,2\n")).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void 따옴표_칸이_아닌_곳의_따옴표를_거부한다() {
        assertThatThrownBy(() -> CsvTable.parse("a,b\nx\"y,2\n")).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void 닫는_따옴표_뒤의_문자를_거부한다() {
        assertThatThrownBy(() -> CsvTable.parse("a,b\n\"x\"y,2\n")).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void 중복_헤더와_빈_헤더를_거부한다() {
        assertThatThrownBy(() -> CsvTable.parse("a,a\n1,2\n")).isInstanceOf(CsvFormatException.class);
        assertThatThrownBy(() -> CsvTable.parse("a,\n1,2\n")).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void 열_개수가_헤더와_다른_행을_거부한다() {
        assertThatThrownBy(() -> CsvTable.parse("a,b\n1,2,3\n")).isInstanceOf(CsvFormatException.class);
        assertThatThrownBy(() -> CsvTable.parse("a,b\n1\n")).isInstanceOf(CsvFormatException.class);
    }

    @Test
    void 없는_열의_값은_빈_문자열이다() {
        CsvTable.Table table = CsvTable.parse("a\n1\n");

        assertThat(table.indexOf("zzz")).isEqualTo(-1);
        assertThat(table.get(table.records().get(0), "zzz")).isEmpty();
    }
}
