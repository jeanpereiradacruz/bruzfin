package com.bruzfin.api.accounts.domain;

import com.bruzfin.api.shared.domain.UuidV7;
import java.util.Objects;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record AccountId(UUID value) {

    public AccountId {
        Objects.requireNonNull(value, "value");
    }

    public static AccountId newId() {
        return new AccountId(UuidV7.next());
    }
}
