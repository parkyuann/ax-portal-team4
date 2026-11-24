package com.axportal.transfer;

/** 설정 가져오기 파일(JSON)의 형식 문제. 422 file 오류로 바뀐다. */
class SettingsFormatException extends RuntimeException {

    SettingsFormatException(String message) {
        super(message);
    }
}
