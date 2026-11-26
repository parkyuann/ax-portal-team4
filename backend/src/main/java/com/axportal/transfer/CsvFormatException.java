package com.axportal.transfer;

/** CSV 문법이 틀렸다. 서비스가 422 VALIDATION_ERROR로 바꾼다. */
public class CsvFormatException extends RuntimeException {

    public CsvFormatException(String message) {
        super(message);
    }
}
