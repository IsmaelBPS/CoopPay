package com.ismael.CoopPay.auth.api;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "email é obrigatório") String email,
        @NotBlank(message = "password é obrigatório") String password
) {
}
