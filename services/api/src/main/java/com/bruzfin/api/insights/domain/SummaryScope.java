package com.bruzfin.api.insights.domain;

/**
 * Filtro "Lar · Só eu" pela visibilidade da conta: o lar vê o que é das contas compartilhadas; "Só eu", o que é das
 * contas privadas do usuário (a regra de visibilidade já esconde as privadas dos outros).
 */
public enum SummaryScope {
    HOUSEHOLD, MINE;

    /** O lançamento entra neste filtro? */
    public boolean includes(boolean shared) {
        return this == HOUSEHOLD ? shared : !shared;
    }
}
