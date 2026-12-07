/**
 * Módulo de contas e cartões do lar. Cada conta é Compartilhada (todos do lar veem e editam) ou
 * Só minha (só o dono); a regra vale nas consultas e na Row-Level Security do PostgreSQL.
 */
@ApplicationModule(displayName = "Contas e cartões")
package com.bruzfin.api.accounts;

import org.springframework.modulith.ApplicationModule;
