package com.bruzfin.api.catalog.application.service;

import com.bruzfin.api.catalog.domain.CatalogException;
import com.bruzfin.api.catalog.domain.CatalogException.Reason;
import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.Objects;
import java.util.UUID;

final class Scopes {

    private Scopes() {
    }

    static UUID household(AccessScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.household().orElseThrow(() -> new CatalogException(Reason.HOUSEHOLD_NOT_READY));
    }
}
