package com.bruzfin.api.catalog.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;

public interface MerchantUseCases {

    List<MerchantView> list(AccessScope scope);

    MerchantView create(AccessScope scope, MerchantCommand command);

    MerchantView update(AccessScope scope, UUID merchantId, MerchantCommand command);

    void delete(AccessScope scope, UUID merchantId);
}
