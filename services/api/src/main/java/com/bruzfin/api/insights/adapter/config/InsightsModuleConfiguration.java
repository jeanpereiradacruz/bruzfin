package com.bruzfin.api.insights.adapter.config;

import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.insights.adapter.out.modules.ModuleSummarySources;
import com.bruzfin.api.insights.application.service.SummaryService;
import com.bruzfin.api.transactions.TransactionQueries;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
}
