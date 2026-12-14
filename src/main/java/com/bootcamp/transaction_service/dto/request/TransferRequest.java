package com.bootcamp.transaction_service.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record TransferRequest(
        @NotBlank @Pattern(regexp = ACCOUNT_NUMBER_PATTERN, message = "Invalid account number format")
        String sourceAccountNumber,
        @NotBlank @Pattern(regexp = ACCOUNT_NUMBER_PATTERN, message = "Invalid account number format")
        String targetAccountNumber,
        @NotNull @Positive BigDecimal amount
        ) {
    public static final String ACCOUNT_NUMBER_PATTERN = "^\\d{3}-\\d{7,8}-\\d-\\d{2}$";
}
