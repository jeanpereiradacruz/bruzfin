-- Lançamentos (KAN-45): compras e entradas manuais numa conta ou cartão.
--
-- O lançamento herda a visibilidade e o dono da conta. As colunas visibility e owner_id são cópias presas à conta
-- por chave estrangeira composta com ON UPDATE CASCADE: tornar a conta "Só minha" esconde os lançamentos dela na
-- mesma hora. A regra é a das contas:
--   household_id = meu lar AND (visibility = 'SHARED' OR owner_id = eu)
-- nas consultas da API e na política de Row-Level Security abaixo.
--
-- Ações das chaves estrangeiras (excluir conta, estabelecimento ou tag) rodam sem a RLS, então alcançam também os
-- lançamentos de contas privadas de outros membros.
--
-- Excluir uma categoria move os lançamentos dela para outra, inclusive os de contas privadas que quem exclui não
-- vê. Para isso a API define, só durante a operação, app.category_scope (categoria de origem) e
-- app.category_target (destino); as políticas *_category_move liberam apenas essas linhas. A leitura inclui o
-- destino porque, num UPDATE com WHERE, o PostgreSQL confere a linha nova também contra as políticas de SELECT.

CREATE FUNCTION app_category_scope() RETURNS UUID
    LANGUAGE sql STABLE PARALLEL SAFE
AS $$ SELECT NULLIF(current_setting('app.category_scope', true), '')::UUID $$;

CREATE FUNCTION app_category_target() RETURNS UUID
    LANGUAGE sql STABLE PARALLEL SAFE
AS $$ SELECT NULLIF(current_setting('app.category_target', true), '')::UUID $$;

CREATE TABLE transaction_entry
(
    id           UUID                     NOT NULL,
    household_id UUID                     NOT NULL,
    account_id   UUID                     NOT NULL,
    visibility   VARCHAR(8)               NOT NULL,
    owner_id     UUID                     NOT NULL,
    created_by   UUID                     NOT NULL,
    direction    VARCHAR(3)               NOT NULL,
    amount       NUMERIC(19, 2)           NOT NULL,
    description  VARCHAR(60)              NOT NULL,
    merchant_id  UUID,
    category_id  UUID                     NOT NULL,
    occurred_on  DATE                     NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT transaction_entry_pk PRIMARY KEY (id),
    CONSTRAINT transaction_entry_household_uk UNIQUE (id, household_id),
    CONSTRAINT transaction_entry_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT transaction_entry_account_fk FOREIGN KEY (account_id, household_id, visibility, owner_id)
        REFERENCES account (id, household_id, visibility, owner_id) ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT transaction_entry_created_by_fk FOREIGN KEY (created_by) REFERENCES app_user (id),
    CONSTRAINT transaction_entry_category_fk FOREIGN KEY (category_id, household_id)
        REFERENCES category (id, household_id),
    CONSTRAINT transaction_entry_merchant_fk FOREIGN KEY (merchant_id, household_id)
        REFERENCES merchant (id, household_id) ON DELETE SET NULL (merchant_id),
    CONSTRAINT transaction_entry_direction_ck CHECK (direction IN ('OUT', 'IN')),
    CONSTRAINT transaction_entry_amount_ck CHECK (amount > 0),
    CONSTRAINT transaction_entry_description_ck CHECK (length(btrim(description)) > 0)
);

CREATE INDEX transaction_entry_month_idx ON transaction_entry (household_id, occurred_on DESC, created_at DESC);
CREATE INDEX transaction_entry_account_idx ON transaction_entry (account_id);
CREATE INDEX transaction_entry_category_idx ON transaction_entry (category_id);
CREATE INDEX transaction_entry_merchant_idx ON transaction_entry (merchant_id);

CREATE TABLE transaction_entry_tag
(
    entry_id     UUID NOT NULL,
    tag_id       UUID NOT NULL,
    household_id UUID NOT NULL,
    CONSTRAINT transaction_entry_tag_pk PRIMARY KEY (entry_id, tag_id),
    CONSTRAINT transaction_entry_tag_entry_fk FOREIGN KEY (entry_id, household_id)
        REFERENCES transaction_entry (id, household_id) ON DELETE CASCADE,
    CONSTRAINT transaction_entry_tag_tag_fk FOREIGN KEY (tag_id, household_id)
        REFERENCES tag (id, household_id) ON DELETE CASCADE
);
CREATE INDEX transaction_entry_tag_tag_idx ON transaction_entry_tag (tag_id);

ALTER TABLE transaction_entry ENABLE ROW LEVEL SECURITY;
ALTER TABLE transaction_entry FORCE ROW LEVEL SECURITY;
CREATE POLICY transaction_entry_visibility ON transaction_entry
    USING (household_id = app_current_household() AND (visibility = 'SHARED' OR owner_id = app_current_user()))
    WITH CHECK (household_id = app_current_household() AND (visibility = 'SHARED' OR owner_id = app_current_user()));
CREATE POLICY transaction_entry_category_move_read ON transaction_entry FOR SELECT
    USING (household_id = app_current_household()
        AND (category_id = app_category_scope() OR category_id = app_category_target()));
CREATE POLICY transaction_entry_category_move ON transaction_entry FOR UPDATE
    USING (household_id = app_current_household() AND category_id = app_category_scope())
    WITH CHECK (household_id = app_current_household() AND category_id = app_category_target());

-- As tags de um lançamento valem o que o lançamento vale: só aparecem para quem o vê.
ALTER TABLE transaction_entry_tag ENABLE ROW LEVEL SECURITY;
ALTER TABLE transaction_entry_tag FORCE ROW LEVEL SECURITY;
CREATE POLICY transaction_entry_tag_visibility ON transaction_entry_tag
    USING (household_id = app_current_household()
        AND EXISTS (SELECT 1 FROM transaction_entry e WHERE e.id = entry_id))
    WITH CHECK (household_id = app_current_household()
        AND EXISTS (SELECT 1 FROM transaction_entry e WHERE e.id = entry_id));
