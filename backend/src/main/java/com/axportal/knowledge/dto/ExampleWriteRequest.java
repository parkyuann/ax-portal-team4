package com.axportal.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** NLP05 예시 등록. 명세 {question:string(1~1000)}이다. */
public record ExampleWriteRequest(
        @NotBlank @Size(max = 1000) String question) {
}