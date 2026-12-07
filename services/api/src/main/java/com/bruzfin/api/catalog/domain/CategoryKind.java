package com.bruzfin.api.catalog.domain;

/**
 * Tipo da categoria. {@link #TRANSFER} ("Não conta nos gastos") é para transferência entre contas e pagamento
 * de fatura: muda o saldo das contas, mas fica fora de entradas, saídas e gráficos, para a fatura do cartão
 * não ser contada duas vezes.
 */
public enum CategoryKind {
    EXPENSE,
    INCOME,
    TRANSFER
}
