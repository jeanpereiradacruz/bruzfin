package com.bruzfin.api.imports.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Compra lida de um arquivo ou de uma notificação, antes de entrar na fila. {@code sourceKey} identifica a origem
 * (o aviso do celular, a linha do arquivo): o mesmo {@code sourceKey} não entra duas vezes.
 */
public record IncomingItem(UUID accountId, boolean income, BigDecimal amount, LocalDate date, String bankText,
        String sourceKey) {

    @Override
    public String toString() {
        return "IncomingItem[income=" + income + ", date=" + date + "]";
    }
}
