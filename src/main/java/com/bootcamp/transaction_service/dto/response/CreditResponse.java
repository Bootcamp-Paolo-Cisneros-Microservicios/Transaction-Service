package com.bootcamp.transaction_service.dto.response;

import java.math.BigDecimal;

public record CreditResponse(String id, BigDecimal outStandingBalance) {
}
