package com.bootcamp.transaction_service.client.account;

import com.bootcamp.transaction_service.dto.request.BalanceUpdateRequest;
import com.bootcamp.transaction_service.dto.response.AccountResponse;
import io.reactivex.rxjava3.core.Single;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PatchExchange;

@HttpExchange("/accounts")
public interface AccountClient {

    @GetExchange("/{id}")
    Single<AccountResponse> findById(@PathVariable String id);

    @PatchExchange("/{id}/balance")
    Single<AccountResponse> updateBalance(@RequestBody BalanceUpdateRequest balanceUpdateRequest,
            @PathVariable String id);

    @GetExchange("/number/{accountNumber}")
    Single<AccountResponse> findByAccountNumber(@PathVariable String accountNumber);
}
