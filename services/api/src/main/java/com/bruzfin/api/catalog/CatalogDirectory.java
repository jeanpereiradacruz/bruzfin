package com.bruzfin.api.catalog;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Consulta aos cadastros do lar para os outros módulos (lançamentos, resumo). Roda na transação de quem chama,
 * com a Row-Level Security do lar já aplicada.
 */
public interface CatalogDirectory {

    Optional<CategoryRef> category(UUID householdId, UUID categoryId);

    /** Todas as categorias do lar (cria as padrão no primeiro acesso, como a listagem da API). */
    List<CategoryRef> categories(UUID householdId);

    boolean merchantExists(UUID householdId, UUID merchantId);

    /**
     * O estabelecimento cujo nome no extrato (ou nome) aparece num texto do banco, para sugerir na fila
     * "Para revisar".
     */
    Optional<MerchantRef> merchantInText(UUID householdId, String bankText);

    Optional<MerchantRef> merchant(UUID householdId, UUID merchantId);

    /** Nome de cada estabelecimento do lar, pelo id (para os gráficos). */
    Map<UUID, String> merchantNames(UUID householdId);

    /** Nome de tag normalizado ("#Compras do Mês" vira "compras-do-mes"), ou vazio se não servir. */
    Optional<String> normalizeTag(String typed);

    /**
     * Garante as tags (nomes já normalizados) no lar, criando as que faltam.
     *
     * @return id de cada tag pelo nome
     * @throws TagLimitReachedException se o lar passaria do limite de tags
     */
    Map<String, UUID> ensureTags(UUID householdId, Collection<String> names);

    /** Categoria vista de fora do módulo. */
    record CategoryRef(UUID id, String name, Kind kind, String icon, BigDecimal monthlyLimit) {

        /** Saídas, entradas ou "Não conta nos gastos" (transferência entre contas e pagamento de fatura). */
        public enum Kind {
            EXPENSE, INCOME, TRANSFER
        }

        @Override
        public String toString() {
            return "CategoryRef[id=" + id + ", kind=" + kind + "]";
        }
    }

    /** Estabelecimento visto de fora do módulo: a categoria e as tags que ele traz para o lançamento. */
    record MerchantRef(UUID id, String name, UUID categoryId, List<String> tags) {

        public MerchantRef {
            tags = List.copyOf(tags);
        }

        @Override
        public String toString() {
            return "MerchantRef[id=" + id + "]";
        }
    }

    /** O lar chegou ao limite de tags. */
    final class TagLimitReachedException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public TagLimitReachedException() {
            super("O lar chegou ao limite de tags.");
        }
    }
}
