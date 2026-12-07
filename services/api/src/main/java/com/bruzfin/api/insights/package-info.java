/**
 * Resumos e gráficos dos gastos: totais do mês, gastos por categoria e alerta de limite. Só lê os lançamentos e os
 * cadastros pelas APIs públicas desses módulos; categorias "Não conta nos gastos" ficam fora das somas.
 */
@ApplicationModule(displayName = "Resumos e gráficos")
package com.bruzfin.api.insights;

import org.springframework.modulith.ApplicationModule;
