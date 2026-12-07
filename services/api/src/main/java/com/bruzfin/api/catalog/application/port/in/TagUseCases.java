package com.bruzfin.api.catalog.application.port.in;

import com.bruzfin.api.shared.tenancy.AccessScope;
import java.util.List;
import java.util.UUID;

public interface TagUseCases {

    List<TagView> list(AccessScope scope);

    TagView create(AccessScope scope, String name);

    TagView rename(AccessScope scope, UUID tagId, String name);

    /** Exclui a tag e a tira dos estabelecimentos. O "Desfazer" do app só envia a exclusão depois do prazo. */
    void delete(AccessScope scope, UUID tagId);
}
