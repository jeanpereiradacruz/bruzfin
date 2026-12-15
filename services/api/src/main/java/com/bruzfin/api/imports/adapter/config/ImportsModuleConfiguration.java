package com.bruzfin.api.imports.adapter.config;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.imports.adapter.out.file.StatementFileReader;
import com.bruzfin.api.imports.adapter.out.modules.ModuleReviewSources;
import com.bruzfin.api.imports.adapter.out.persistence.JdbcReviewRepository;
import com.bruzfin.api.imports.application.service.ImportService;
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
    ModuleReviewSources reviewSources(AccountDirectory accounts, CatalogDirectory catalog, TransactionQueries queries,
            TransactionRecorder recorder) {
        return new ModuleReviewSources(accounts, catalog, queries, recorder);
    }

    @Bean
    ReviewService reviewService(JdbcClient jdbc, ModuleReviewSources sources,
            PlatformTransactionManager transactionManager) {
        return new ReviewService(new JdbcReviewRepository(jdbc), sources, new TransactionTemplate(transactionManager),
                Clock.systemUTC());
    }

    @Bean
    ImportService importService(ModuleReviewSources sources, ReviewService review,
            PlatformTransactionManager transactionManager) {
        return new ImportService(new StatementFileReader(), sources, review,
                new TransactionTemplate(transactionManager), Clock.systemUTC());
    }
}
