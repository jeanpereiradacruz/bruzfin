-- Gráficos (KAN-49): cada usuário monta os seus na aba Gráficos. Só guardam a configuração; os números são
-- calculados na hora a partir dos lançamentos que o usuário vê.
--
-- Diferente de contas e cadastros, um gráfico não é do lar: nem os outros membros veem. A regra da RLS é
--   household_id = meu lar AND owner_id = eu

CREATE TABLE chart
(
    id           UUID                     NOT NULL,
    household_id UUID                     NOT NULL,
    owner_id     UUID                     NOT NULL,
    name         VARCHAR(40)              NOT NULL,
    chart_type   VARCHAR(8)               NOT NULL,
    data         VARCHAR(8)               NOT NULL,
    group_by     VARCHAR(10)              NOT NULL,
    period       VARCHAR(16)              NOT NULL,
    from_month   DATE,
    to_month     DATE,
    position     INTEGER                  NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chart_pk PRIMARY KEY (id),
    CONSTRAINT chart_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT chart_owner_fk FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT chart_name_ck CHECK (length(btrim(name)) > 0),
    CONSTRAINT chart_type_ck CHECK (chart_type IN ('BAR', 'LINE', 'DONUT')),
    CONSTRAINT chart_data_ck CHECK (data IN ('OUT', 'IN', 'IN_OUT', 'BALANCE')),
    CONSTRAINT chart_group_by_ck CHECK (group_by IN ('NONE', 'CATEGORY', 'MERCHANT', 'TAG', 'ACCOUNT')),
    CONSTRAINT chart_period_ck CHECK (period IN ('THIS_MONTH', 'LAST_6_MONTHS', 'THIS_YEAR', 'CUSTOM')),
    CONSTRAINT chart_custom_period_ck CHECK (
        (period = 'CUSTOM' AND from_month IS NOT NULL AND to_month IS NOT NULL AND from_month <= to_month)
        OR (period <> 'CUSTOM' AND from_month IS NULL AND to_month IS NULL))
);

CREATE INDEX chart_owner_idx ON chart (owner_id, position);

-- Quem já recebeu os gráficos padrão (para não recriá-los depois que o usuário excluir todos).
CREATE TABLE chart_board
(
    owner_id     UUID                     NOT NULL,
    household_id UUID                     NOT NULL,
    seeded_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chart_board_pk PRIMARY KEY (owner_id),
    CONSTRAINT chart_board_household_fk FOREIGN KEY (household_id) REFERENCES household (id) ON DELETE CASCADE,
    CONSTRAINT chart_board_owner_fk FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE CASCADE
);

ALTER TABLE chart ENABLE ROW LEVEL SECURITY;
ALTER TABLE chart FORCE ROW LEVEL SECURITY;
CREATE POLICY chart_owner ON chart
    USING (household_id = app_current_household() AND owner_id = app_current_user())
    WITH CHECK (household_id = app_current_household() AND owner_id = app_current_user());

ALTER TABLE chart_board ENABLE ROW LEVEL SECURITY;
ALTER TABLE chart_board FORCE ROW LEVEL SECURITY;
CREATE POLICY chart_board_owner ON chart_board
    USING (household_id = app_current_household() AND owner_id = app_current_user())
    WITH CHECK (household_id = app_current_household() AND owner_id = app_current_user());
