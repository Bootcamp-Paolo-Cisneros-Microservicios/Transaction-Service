package com.bootcamp.transaction_service.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record ThirdPartyCreditPaymentResponse(
        String sourceAccountNumber,
        String creditId,
        BigDecimal amount,
        BigDecimal commission,
        BigDecimal creditOutstandingBalance,
        LocalDateTime localDateTime
) {
}
