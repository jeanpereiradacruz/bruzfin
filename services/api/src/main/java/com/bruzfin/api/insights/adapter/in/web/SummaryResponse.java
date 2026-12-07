package com.bruzfin.api.insights.adapter.in.web;

import com.bruzfin.api.insights.domain.CategorySpending;
import com.bruzfin.api.insights.domain.MonthSummary;
import com.bruzfin.api.insights.domain.SummaryScope;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Schema(name = "MonthSummary", description = "Resumo do mês. Valores em reais como texto decimal (\"8500.00\")")
record SummaryResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-11") String month,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SummaryScope scope,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Entradas (categorias de Entradas)",
                example = "8500.00") String income,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Saídas (categorias de Saídas)",
                example = "2416.27") String expense,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Entradas menos saídas; pode ser negativo",
                example = "6083.73") String balance,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Gastos por categoria, do maior para o menor")
        List<Category> categories) {

    static SummaryResponse from(MonthSummary s) {
        return new SummaryResponse(s.month().toString(), s.scope(), text(s.income()), text(s.expense()),
                text(s.balance()), s.categories().stream().map(Category::from).toList());
    }

    private static String text(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    @Schema(name = "CategorySpending", description = "Gasto do mês numa categoria de Saídas")
    record Category(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID categoryId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String icon,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "314.37") String spent,
            @Schema(description = "Limite mensal, se houver", example = "1200.00") String monthlyLimit,
            @Schema(description = "Percentual do limite já gasto (arredondado para baixo)", example = "26")
            Integer limitPercent,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    description = "Gastos chegaram a 80% do limite: mostrar o aviso no app") boolean nearLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Gastos passaram do limite")
            boolean overLimit) {

        static Category from(CategorySpending c) {
            return new Category(c.categoryId(), c.name(), c.icon(), text(c.spent()), text(c.monthlyLimit()),
                    c.limitPercent(), c.nearLimit(), c.overLimit());
        }
    }
}
