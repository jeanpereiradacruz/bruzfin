-- Contas e cartões (KAN-41).
--
-- Visibilidade: SHARED (todos do lar veem e editam) ou PRIVATE (só o dono). A regra
--   household_id = meu lar AND (visibility = 'SHARED' OR owner_id = eu)
-- vale nas consultas da API e na política de Row-Level Security abaixo.
--
-- Conta que paga a fatura de um cartão: quem vê o cartão precisa ver a conta. Por isso o cartão guarda,
-- além do id, a visibilidade e o dono da conta pagadora (payment_visibility, payment_owner_id), presos à
-- conta por chave estrangeira com ON UPDATE CASCADE. Chaves estrangeiras ignoram a RLS, então a regra
-- account_payment_visible_ck vale mesmo quando quem altera a conta não enxerga o cartão (cartão
-- "Só minha" de outro membro): tornar privada uma conta que paga o cartão de outra pessoa é recusado.

CREATE TABLE account
(
    id                 UUID                     NOT NULL,
    household_id       UUID                     NOT NULL,
    owner_id           UUID                     NOT NULL,
    type               VARCHAR(12)              NOT NULL,
    name               VARCHAR(40)              NOT NULL,
    visibility         VARCHAR(8)               NOT NULL,
    include_in_total   BOOLEAN                  NOT NULL,
    opening_balance    NUMERIC(19, 2),
    credit_limit       NUMERIC(19, 2),
    closing_day        SMALLINT,
    due_day            SMALLINT,
    payment_account_id UUID,
    payment_visibility VARCHAR(8),
    payment_owner_id   UUID,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT account_pk PRIMARY KEY (id),
    CONSTRAINT account_payment_target_uk UNIQUE (id, household_id, visibility, owner_id),
    CONSTRAINT account_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT account_owner_fk FOREIGN KEY (owner_id) REFERENCES app_user (id),
    CONSTRAINT account_payment_account_fk
        FOREIGN KEY (payment_account_id, household_id, payment_visibility, payment_owner_id)
            REFERENCES account (id, household_id, visibility, owner_id) ON UPDATE CASCADE,
    CONSTRAINT account_type_ck CHECK (type IN ('CHECKING', 'SAVINGS', 'CASH', 'CREDIT_CARD')),
    CONSTRAINT account_visibility_ck CHECK (visibility IN ('SHARED', 'PRIVATE')),
    CONSTRAINT account_name_ck CHECK (length(btrim(name)) > 0),
    CONSTRAINT account_kind_fields_ck CHECK (
        CASE
            WHEN type = 'CREDIT_CARD' THEN opening_balance IS NULL
                AND credit_limit IS NOT NULL AND closing_day IS NOT NULL AND due_day IS NOT NULL
                AND payment_account_id IS NOT NULL AND payment_visibility IS NOT NULL AND payment_owner_id IS NOT NULL
            ELSE opening_balance IS NOT NULL
                AND credit_limit IS NULL AND closing_day IS NULL AND due_day IS NULL
                AND payment_account_id IS NULL AND payment_visibility IS NULL AND payment_owner_id IS NULL
            END),
    CONSTRAINT account_credit_limit_ck CHECK (credit_limit > 0),
    CONSTRAINT account_days_ck CHECK (closing_day BETWEEN 1 AND 31 AND due_day BETWEEN 1 AND 31),
    CONSTRAINT account_payment_not_self_ck CHECK (payment_account_id <> id),
    CONSTRAINT account_payment_visible_ck CHECK (
        payment_account_id IS NULL
            OR payment_visibility = 'SHARED'
            OR (visibility = 'PRIVATE' AND payment_owner_id = owner_id))
);

CREATE INDEX account_household_idx ON account (household_id, created_at);
CREATE INDEX account_payment_account_idx ON account (payment_account_id);

ALTER TABLE account ENABLE ROW LEVEL SECURITY;
ALTER TABLE account FORCE ROW LEVEL SECURITY;
CREATE POLICY account_visibility ON account
    USING (household_id = app_current_household() AND (visibility = 'SHARED' OR owner_id = app_current_user()))
    WITH CHECK (household_id = app_current_household() AND (visibility = 'SHARED' OR owner_id = app_current_user()));
