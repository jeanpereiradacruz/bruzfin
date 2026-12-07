package com.bruzfin.api.catalog.adapter.config;

import com.bruzfin.api.catalog.CatalogDirectory;
import com.bruzfin.api.catalog.CategoryEntries;
import com.bruzfin.api.catalog.adapter.in.module.CatalogDirectoryAdapter;
import com.bruzfin.api.catalog.adapter.in.module.CatalogHouseholdDataProbe;
import com.bruzfin.api.catalog.adapter.out.persistence.JdbcCategoryRepository;
import com.bruzfin.api.catalog.adapter.out.persistence.JdbcMerchantRepository;
import com.bruzfin.api.catalog.adapter.out.persistence.JdbcTagRepository;
import com.bruzfin.api.catalog.application.port.out.CategoryRepository;
import com.bruzfin.api.catalog.application.port.out.MerchantRepository;
import com.bruzfin.api.catalog.application.port.out.TagRepository;
import com.bruzfin.api.catalog.application.service.CategoryService;
import com.bruzfin.api.catalog.application.service.MerchantService;
import com.bruzfin.api.catalog.application.service.TagService;
import com.bruzfin.api.household.HouseholdDataProbe;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class CatalogModuleConfiguration {

    @Bean
    CategoryRepository categoryRepository(JdbcClient jdbc) {
        return new JdbcCategoryRepository(jdbc);
    }

    @Bean
    MerchantRepository merchantRepository(JdbcClient jdbc) {
        return new JdbcMerchantRepository(jdbc);
    }

    @Bean
    TagRepository tagRepository(JdbcClient jdbc) {
        return new JdbcTagRepository(jdbc);
    }

    @Bean
    CategoryService categoryService(CategoryRepository categories, MerchantRepository merchants,
            ObjectProvider<CategoryEntries> entries, PlatformTransactionManager transactionManager) {
        return new CategoryService(categories, merchants, entries.orderedStream().toList(),
                new TransactionTemplate(transactionManager), Clock.systemUTC());
    }

    @Bean
    CatalogDirectory catalogDirectory(CategoryRepository categories, MerchantRepository merchants,
            TagRepository tags) {
        return new CatalogDirectoryAdapter(categories, merchants, tags, Clock.systemUTC());
    }

    @Bean
    MerchantService merchantService(MerchantRepository merchants, CategoryRepository categories, TagRepository tags,
            PlatformTransactionManager transactionManager) {
        return new MerchantService(merchants, categories, tags, new TransactionTemplate(transactionManager),
                Clock.systemUTC());
    }

    @Bean
    TagService tagService(TagRepository tags, PlatformTransactionManager transactionManager) {
        return new TagService(tags, new TransactionTemplate(transactionManager), Clock.systemUTC());
    }

    @Bean
    HouseholdDataProbe catalogHouseholdDataProbe(MerchantRepository merchants, TagRepository tags) {
        return new CatalogHouseholdDataProbe(merchants, tags);
    }
}
