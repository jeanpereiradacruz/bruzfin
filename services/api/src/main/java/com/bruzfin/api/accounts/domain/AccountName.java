package com.bruzfin.api.accounts.domain;

import java.util.Objects;
import org.jmolecules.ddd.annotation.ValueObject;

/** Nome da conta ou do cartão: de 1 a 40 caracteres, sem espaços sobrando. */
@ValueObject
public record AccountName(String value) {

    public static final int MAX_LENGTH = 40;

    public AccountName {
        Objects.requireNonNull(value, "value");
        value = value.strip().replaceAll("\\s+", " ");
        if (value.isEmpty() || value.length() > MAX_LENGTH) {
            throw new AccountException(AccountException.Reason.INVALID_NAME);
        }
    }

    /** O nome é dado do usuário: fora de logs. */
    @Override
    public String toString() {
        return "AccountName[****]";
    }
}
