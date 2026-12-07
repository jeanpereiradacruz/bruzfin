-- Cadastros do lar (KAN-43): categorias, estabelecimentos e tags, compartilhados por todos os membros.
--
-- Tudo é do lar: a Row-Level Security deixa ver e alterar só as linhas de app_current_household().
-- As chaves estrangeiras compostas (id, household_id) garantem que um estabelecimento só aponte para
-- categoria e tags do próprio lar, mesmo que alguém passe o id de outro lar.

CREATE TABLE category
(
    id            UUID                     NOT NULL,
    household_id  UUID                     NOT NULL,
    name          VARCHAR(40)              NOT NULL,
    kind          VARCHAR(8)               NOT NULL,
    icon          VARCHAR(12)              NOT NULL,
    monthly_limit NUMERIC(19, 2),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT category_pk PRIMARY KEY (id),
    CONSTRAINT category_household_uk UNIQUE (id, household_id),
    CONSTRAINT category_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT category_kind_ck CHECK (kind IN ('EXPENSE', 'INCOME', 'TRANSFER')),
    CONSTRAINT category_name_ck CHECK (length(btrim(name)) > 0),
    -- Limite mensal só em categorias de saída.
    CONSTRAINT category_limit_ck CHECK (monthly_limit IS NULL OR (kind = 'EXPENSE' AND monthly_limit > 0))
);
CREATE UNIQUE INDEX category_name_uk ON category (household_id, lower(name));

CREATE TABLE merchant
(
    id             UUID                     NOT NULL,
    household_id   UUID                     NOT NULL,
    name           VARCHAR(60)              NOT NULL,
    statement_name VARCHAR(60),
    -- Nome no extrato normalizado (sem acentos, maiúsculas, espaços simples): é o que a importação compara.
    statement_key  VARCHAR(60),
    category_id    UUID                     NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT merchant_pk PRIMARY KEY (id),
    CONSTRAINT merchant_household_uk UNIQUE (id, household_id),
    CONSTRAINT merchant_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT merchant_category_fk FOREIGN KEY (category_id, household_id) REFERENCES category (id, household_id),
    CONSTRAINT merchant_name_ck CHECK (length(btrim(name)) > 0),
    CONSTRAINT merchant_statement_ck CHECK ((statement_name IS NULL) = (statement_key IS NULL))
);
CREATE UNIQUE INDEX merchant_name_uk ON merchant (household_id, lower(name));
CREATE UNIQUE INDEX merchant_statement_uk ON merchant (household_id, statement_key) WHERE statement_key IS NOT NULL;
CREATE INDEX merchant_category_idx ON merchant (category_id);

CREATE TABLE tag
(
    id           UUID                     NOT NULL,
    household_id UUID                     NOT NULL,
    name         VARCHAR(30)              NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT tag_pk PRIMARY KEY (id),
    CONSTRAINT tag_household_uk UNIQUE (id, household_id),
    CONSTRAINT tag_name_uk UNIQUE (household_id, name),
    CONSTRAINT tag_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT tag_name_ck CHECK (name ~ '^[a-z0-9]+(-[a-z0-9]+)*$')
);

-- Tags padrão do estabelecimento: entram sozinhas em toda compra feita nele (fase 6).
CREATE TABLE merchant_tag
(
    merchant_id  UUID NOT NULL,
    tag_id       UUID NOT NULL,
    household_id UUID NOT NULL,
    CONSTRAINT merchant_tag_pk PRIMARY KEY (merchant_id, tag_id),
    CONSTRAINT merchant_tag_merchant_fk FOREIGN KEY (merchant_id, household_id)
        REFERENCES merchant (id, household_id) ON DELETE CASCADE,
    CONSTRAINT merchant_tag_tag_fk FOREIGN KEY (tag_id, household_id)
        REFERENCES tag (id, household_id) ON DELETE CASCADE
);
CREATE INDEX merchant_tag_tag_idx ON merchant_tag (tag_id);

ALTER TABLE category ENABLE ROW LEVEL SECURITY;
ALTER TABLE category FORCE ROW LEVEL SECURITY;
CREATE POLICY category_isolation ON category
    USING (household_id = app_current_household())
    WITH CHECK (household_id = app_current_household());

ALTER TABLE merchant ENABLE ROW LEVEL SECURITY;
ALTER TABLE merchant FORCE ROW LEVEL SECURITY;
CREATE POLICY merchant_isolation ON merchant
    USING (household_id = app_current_household())
    WITH CHECK (household_id = app_current_household());

ALTER TABLE tag ENABLE ROW LEVEL SECURITY;
ALTER TABLE tag FORCE ROW LEVEL SECURITY;
CREATE POLICY tag_isolation ON tag
    USING (household_id = app_current_household())
    WITH CHECK (household_id = app_current_household());

ALTER TABLE merchant_tag ENABLE ROW LEVEL SECURITY;
ALTER TABLE merchant_tag FORCE ROW LEVEL SECURITY;
CREATE POLICY merchant_tag_isolation ON merchant_tag
    USING (household_id = app_current_household())
    WITH CHECK (household_id = app_current_household());
