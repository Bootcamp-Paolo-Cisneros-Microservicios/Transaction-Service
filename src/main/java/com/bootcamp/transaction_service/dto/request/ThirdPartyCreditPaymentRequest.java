package com.bootcamp.transaction_service.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record ThirdPartyCreditPaymentRequest(
        @NotBlank @Pattern(regexp = TransferRequest.ACCOUNT_NUMBER_PATTERN, message = "Invalid account number format")
        String sourceAccountNumber,
        @NotBlank String creditId,
        @NotNull @Positive BigDecimal amount
) {
}
