package com.axportal.knowledge.dto;

/** 명세 15절 IntentExample 모델. */
public record ExampleResponse(
        String id,
        String intentId,
        String question,
        boolean active,
        int version) {
}