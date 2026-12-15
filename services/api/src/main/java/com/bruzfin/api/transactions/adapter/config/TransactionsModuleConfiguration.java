package com.bruzfin.api.transactions.adapter.config;

import com.bruzfin.api.accounts.AccountDirectory;
import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.transactions.adapter.in.module.EntryModuleAdapters;
import com.bruzfin.api.transactions.adapter.in.module.EntryRecorderAdapter;
import com.bruzfin.api.transactions.adapter.out.modules.DirectoryEntryAccounts;
import com.bruzfin.api.transactions.adapter.out.modules.DirectoryEntryCatalog;
import com.bruzfin.api.transactions.adapter.out.persistence.JdbcTransactionRepository;
import com.bruzfin.api.transactions.application.port.out.TransactionRepository;
import com.bruzfin.api.transactions.application.service.TransactionService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class TransactionsModuleConfiguration {

    @Bean
    TransactionRepository transactionRepository(JdbcClient jdbc) {
        return new JdbcTransactionRepository(jdbc);
    }

    @Bean
    TransactionService transactionService(TransactionRepository entries, AccountDirectory accounts,
            CatalogDirectory catalog, PlatformTransactionManager transactionManager) {
        return new TransactionService(entries, new DirectoryEntryAccounts(accounts), new DirectoryEntryCatalog(catalog),
                new TransactionTemplate(transactionManager), Clock.systemUTC());
    }

    /** Lançar a partir da fila "Para revisar" (importação e notificações). */
    @Bean
    EntryRecorderAdapter entryRecorder(TransactionService transactions) {
        return new EntryRecorderAdapter(transactions);
    }

    /** Saldo das contas, lançamentos por categoria e dados do lar, para os outros módulos. */
    @Bean
    EntryModuleAdapters transactionModuleAdapters(TransactionRepository entries) {
        return new EntryModuleAdapters(entries);
    }
}
