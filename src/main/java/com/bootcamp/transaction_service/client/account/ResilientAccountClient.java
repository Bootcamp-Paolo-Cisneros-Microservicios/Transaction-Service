package com.bootcamp.transaction_service.client.account;

import com.bootcamp.transaction_service.dto.request.BalanceUpdateRequest;
import com.bootcamp.transaction_service.dto.response.AccountResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import io.reactivex.rxjava3.core.Single;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@CircuitBreaker(name = "account-service")
@TimeLimiter(name = "account-service")
public class ResilientAccountClient {

    private final AccountClient accountClient;

    public Single<AccountResponse> findById(String id) {
        return accountClient.findById(id);
    }

    public Single<AccountResponse> updateBalance(BalanceUpdateRequest balanceUpdateRequest, String id) {
        return accountClient.updateBalance(balanceUpdateRequest, id);
    }

    public Single<AccountResponse> findByAccountNumber(String accountNumber) {
        return accountClient.findByAccountNumber(accountNumber);
    }
}
