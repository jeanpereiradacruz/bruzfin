package com.bruzfin.api.insights.adapter.config;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.insights.adapter.out.modules.ModuleChartSources;
import com.bruzfin.api.insights.adapter.out.modules.ModuleSummarySources;
import com.bruzfin.api.insights.adapter.out.persistence.JdbcChartRepository;
import com.bruzfin.api.insights.application.service.ChartService;
import com.bruzfin.api.insights.application.service.SummaryService;
import com.bruzfin.api.transactions.TransactionQueries;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class InsightsModuleConfiguration {

    @Bean
    SummaryService summaryService(TransactionQueries transactions, CatalogDirectory catalog,
            PlatformTransactionManager transactionManager) {
        // Não é só leitura: o primeiro acesso do lar grava as categorias padrão.
        return new SummaryService(new ModuleSummarySources(transactions, catalog),
                new TransactionTemplate(transactionManager));
    }

    @Bean
    ChartService chartService(JdbcClient jdbc, TransactionQueries transactions, CatalogDirectory catalog,
            AccountDirectory accounts, PlatformTransactionManager transactionManager) {
        return new ChartService(new JdbcChartRepository(jdbc), new ModuleChartSources(transactions, catalog, accounts),
                new TransactionTemplate(transactionManager), Clock.systemUTC());
    }
}
