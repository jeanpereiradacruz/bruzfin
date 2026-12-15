-- Fila "Para revisar" (KAN-52): compras que vieram de um arquivo do banco ou de uma notificação e só viram
-- lançamento quando alguém do lar confirma.
--
-- O item herda a visibilidade e o dono da conta de destino, como os lançamentos (chave estrangeira composta com
-- ON UPDATE CASCADE): numa conta "Só minha", só o dono vê o que veio dela. Regra:
--   household_id = meu lar AND (visibility = 'SHARED' OR owner_id = eu)
--
-- fingerprint identifica a origem (o aviso do celular ou a linha do arquivo): reenviar o mesmo não cria outro
-- item. A unicidade vale para o lar todo, mesmo nas linhas que a RLS esconde.
--
-- duplicate_entry_id / duplicate_item_id: o lançamento ou o item pendente de outra origem que parece ser a mesma
-- compra (mesma conta, direção e valor, até 3 dias de diferença). transaction_id: o lançamento criado ao confirmar.
-- text_key é o texto do banco normalizado: a próxima compra com o mesmo texto recebe a mesma sugestão.

CREATE TABLE review_item
(
    id                 UUID                     NOT NULL,
    household_id       UUID                     NOT NULL,
    account_id         UUID                     NOT NULL,
    visibility         VARCHAR(8)               NOT NULL,
    owner_id           UUID                     NOT NULL,
    created_by         UUID                     NOT NULL,
    origin             VARCHAR(12)              NOT NULL,
    fingerprint        VARCHAR(64)              NOT NULL,
    direction          VARCHAR(3)               NOT NULL,
    amount             NUMERIC(19, 2)           NOT NULL,
    occurred_on        DATE                     NOT NULL,
    bank_text          VARCHAR(200)             NOT NULL,
    text_key           VARCHAR(200)             NOT NULL,
    status             VARCHAR(9)               NOT NULL,
    suggestion         VARCHAR(9)               NOT NULL,
    merchant_id        UUID,
    category_id        UUID,
    tags               TEXT[]                   NOT NULL DEFAULT '{}',
    duplicate_entry_id UUID,
    duplicate_item_id  UUID,
    transaction_id     UUID,
    decided_by         UUID,
    decided_at         TIMESTAMP WITH TIME ZONE,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT review_item_pk PRIMARY KEY (id),
    CONSTRAINT review_item_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT review_item_account_fk FOREIGN KEY (account_id, household_id, visibility, owner_id)
        REFERENCES account (id, household_id, visibility, owner_id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT review_item_created_by_fk FOREIGN KEY (created_by) REFERENCES app_user (id),
    CONSTRAINT review_item_merchant_fk FOREIGN KEY (merchant_id, household_id)
        REFERENCES merchant (id, household_id) ON DELETE SET NULL (merchant_id),
    CONSTRAINT review_item_category_fk FOREIGN KEY (category_id, household_id)
        REFERENCES category (id, household_id) ON DELETE SET NULL (category_id),
    CONSTRAINT review_item_duplicate_entry_fk FOREIGN KEY (duplicate_entry_id)
        REFERENCES transaction_entry (id) ON DELETE SET NULL,
    CONSTRAINT review_item_duplicate_item_fk FOREIGN KEY (duplicate_item_id)
        REFERENCES review_item (id) ON DELETE SET NULL,
    CONSTRAINT review_item_transaction_fk FOREIGN KEY (transaction_id)
        REFERENCES transaction_entry (id) ON DELETE SET NULL,
    CONSTRAINT review_item_origin_ck CHECK (origin IN ('FILE', 'NOTIFICATION')),
    CONSTRAINT review_item_direction_ck CHECK (direction IN ('OUT', 'IN')),
    CONSTRAINT review_item_amount_ck CHECK (amount > 0),
    CONSTRAINT review_item_status_ck CHECK (status IN ('PENDING', 'CONFIRMED', 'IGNORED')),
    CONSTRAINT review_item_suggestion_ck CHECK (suggestion IN ('STATEMENT', 'HISTORY', 'NONE'))
);

CREATE UNIQUE INDEX review_item_fingerprint_uk ON review_item (household_id, origin, fingerprint);
CREATE INDEX review_item_pending_idx ON review_item (household_id, occurred_on DESC) WHERE status = 'PENDING';
CREATE INDEX review_item_account_idx ON review_item (account_id, direction, amount, occurred_on);
CREATE INDEX review_item_text_idx ON review_item (household_id, text_key, decided_at DESC) WHERE status = 'CONFIRMED';
CREATE INDEX review_item_duplicate_entry_idx ON review_item (duplicate_entry_id);
CREATE INDEX review_item_duplicate_item_idx ON review_item (duplicate_item_id);
CREATE INDEX review_item_transaction_idx ON review_item (transaction_id);
-- As chaves estrangeiras que apagam merchant/categoria precisam achar as linhas rápido.
CREATE INDEX review_item_merchant_idx ON review_item (merchant_id);
CREATE INDEX review_item_category_idx ON review_item (category_id);

ALTER TABLE review_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE review_item FORCE ROW LEVEL SECURITY;
CREATE POLICY review_item_visibility ON review_item
    USING (household_id = app_current_household() AND (visibility = 'SHARED' OR owner_id = app_current_user()))
    WITH CHECK (household_id = app_current_household() AND (visibility = 'SHARED' OR owner_id = app_current_user()));
