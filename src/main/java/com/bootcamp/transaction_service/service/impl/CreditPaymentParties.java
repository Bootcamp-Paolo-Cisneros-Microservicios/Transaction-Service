package com.bootcamp.transaction_service.service.impl;

import com.bootcamp.transaction_service.dto.response.AccountResponse;
import com.bootcamp.transaction_service.dto.response.CreditResponse;

public record CreditPaymentParties(AccountResponse source, CreditResponse credit) {
}
