package com.bruzfin.api.imports.adapter.config;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.imports.adapter.out.modules.ModuleReviewSources;
import com.bruzfin.api.imports.adapter.out.persistence.JdbcReviewRepository;
import com.bruzfin.api.imports.application.service.ReviewService;
import com.bruzfin.api.transactions.TransactionQueries;
import com.bruzfin.api.transactions.TransactionRecorder;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class ImportsModuleConfiguration {

    @Bean
    ReviewService reviewService(JdbcClient jdbc, AccountDirectory accounts, CatalogDirectory catalog,
            TransactionQueries queries, TransactionRecorder recorder, PlatformTransactionManager transactionManager) {
        return new ReviewService(new JdbcReviewRepository(jdbc),
                new ModuleReviewSources(accounts, catalog, queries, recorder),
                new TransactionTemplate(transactionManager), Clock.systemUTC());
    }
}
