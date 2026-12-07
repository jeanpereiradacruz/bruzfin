package com.bruzfin.api.accounts.adapter.config;

import com.bruzfin.api.accounts.adapter.in.module.AccountsHouseholdDataProbe;
import com.bruzfin.api.accounts.adapter.out.persistence.JdbcAccountRepository;
import com.bruzfin.api.accounts.application.port.out.AccountRepository;
import com.bruzfin.api.accounts.application.service.AccountService;
import com.bruzfin.api.household.HouseholdDataProbe;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Liga os casos de uso de contas aos adapters. O {@link AccountService} atende os cinco casos de uso. */
@Configuration(proxyBeanMethods = false)
class AccountsModuleConfiguration {

    @Bean
    AccountRepository accountRepository(JdbcClient jdbc) {
        return new JdbcAccountRepository(jdbc);
    }

    @Bean
    AccountService accountService(AccountRepository accounts, PlatformTransactionManager transactionManager) {
        return new AccountService(accounts, new TransactionTemplate(transactionManager), Clock.systemUTC());
    }

    @Bean
    HouseholdDataProbe accountsHouseholdDataProbe(AccountRepository accounts) {
        return new AccountsHouseholdDataProbe(accounts);
    }
}
