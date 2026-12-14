package com.bootcamp.transaction_service.config;

import com.bootcamp.transaction_service.client.account.AccountClient;
import com.bootcamp.transaction_service.client.credit.CreditClient;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.service.registry.HttpServiceGroup;
import org.springframework.web.service.registry.ImportHttpServices;

@Configuration
@ImportHttpServices(
        group = "account-service", types = AccountClient.class,
        clientType = HttpServiceGroup.ClientType.WEB_CLIENT
)
@ImportHttpServices(
        group = "credit-service", types = CreditClient.class,
        clientType = HttpServiceGroup.ClientType.WEB_CLIENT
)
public class HttpClientConfig {
}
