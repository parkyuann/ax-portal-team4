package com.axportal.auth.dto;

public record AuthConfigResponse(
        String mode,
        String csrfToken) {
}