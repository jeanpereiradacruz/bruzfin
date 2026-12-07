package com.bruzfin.api.catalog.domain;

import java.util.Objects;

/** Regra dos cadastros violada. A mensagem é segura para mostrar ao usuário (sem nomes nem valores). */
public class CatalogException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        HOUSEHOLD_NOT_READY("Seu lar ainda está sendo preparado. Tente de novo em instantes."),
        CATEGORY_NOT_FOUND("Categoria não encontrada."),
        MERCHANT_NOT_FOUND("Estabelecimento não encontrado."),
        TAG_NOT_FOUND("Tag não encontrada."),
        INVALID_CATEGORY_NAME("O nome da categoria precisa ter de 1 a 40 caracteres."),
        INVALID_MERCHANT_NAME("O nome do estabelecimento precisa ter de 1 a 60 caracteres."),
        INVALID_STATEMENT_NAME("O nome no extrato pode ter até 60 caracteres."),
        INVALID_TAG_NAME("A tag pode ter até 30 letras sem acento, números e hífens, sem espaços."),
        INVALID_LIMIT("O limite mensal precisa ser maior que zero, com no máximo duas casas decimais."),
        LIMIT_ONLY_FOR_EXPENSES("Só categorias de saída têm limite mensal."),
        CATEGORY_NAME_TAKEN("Já existe uma categoria com esse nome."),
        MERCHANT_NAME_TAKEN("Já existe um estabelecimento com esse nome."),
        STATEMENT_NAME_TAKEN("Outro estabelecimento já usa esse nome no extrato."),
        TAG_NAME_TAKEN("Já existe uma tag com esse nome."),
        REPLACEMENT_REQUIRED("Escolha para qual categoria vão os estabelecimentos e lançamentos desta."),
        INVALID_REPLACEMENT("A categoria de destino precisa ser outra categoria do mesmo tipo."),
        LAST_CATEGORY_OF_KIND("Esta é a única categoria deste tipo. Crie outra antes de excluir."),
        CATEGORY_KIND_IN_USE("Esta categoria já tem lançamentos, então o tipo dela não pode mudar."),
        TOO_MANY_TAGS_ON_MERCHANT("Um estabelecimento pode ter até 10 tags padrão."),
        TOO_MANY_CATEGORIES("O lar chegou ao limite de 100 categorias."),
        TOO_MANY_MERCHANTS("O lar chegou ao limite de 2.000 estabelecimentos."),
        TOO_MANY_TAGS("O lar chegou ao limite de 500 tags.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }

    private final Reason reason;

    public CatalogException(Reason reason) {
        super(Objects.requireNonNull(reason, "reason").message());
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
