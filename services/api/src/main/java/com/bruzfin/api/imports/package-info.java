/**
 * Importação de extratos e leitura de notificações do banco: tudo entra na fila "Para revisar", com sugestão de
 * estabelecimento e categoria e aviso de duplicidade, e só vira lançamento quando alguém do lar confirma. Usa os
 * lançamentos, as contas e os cadastros pelas APIs públicas desses módulos.
 */
@ApplicationModule(displayName = "Importação e notificações")
package com.bruzfin.api.imports;

import org.springframework.modulith.ApplicationModule;
