package com.bootcamp.transaction_service.client.credit;

import com.bootcamp.transaction_service.dto.request.AmountRequest;
import com.bootcamp.transaction_service.dto.response.CreditResponse;
import io.reactivex.rxjava3.core.Single;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PatchExchange;

@HttpExchange("/credits")
public interface CreditClient {

    @GetExchange("/{id}")
    Single<CreditResponse> findById(@PathVariable String id);

    @PatchExchange("/{id}/payment")
    Single<CreditResponse> pay(@RequestBody AmountRequest amountRequest, @PathVariable String id);

    @PatchExchange("/{id}/charge")
    Single<CreditResponse> charge(@RequestBody AmountRequest amountRequest, @PathVariable String id);
}
