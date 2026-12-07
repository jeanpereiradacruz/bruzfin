/**
 * Lançamentos: compras e entradas numa conta ou cartão. O lançamento herda a visibilidade e o dono da conta
 * (regra aplicada nas consultas e na Row-Level Security) e ajusta o saldo dela.
 */
@ApplicationModule(displayName = "Lançamentos")
package com.bruzfin.api.transactions;

import org.springframework.modulith.ApplicationModule;
