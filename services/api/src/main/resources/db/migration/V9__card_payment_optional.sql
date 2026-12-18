-- Cartão sem conta de pagamento (KAN-56): o foco são as compras do cartão; quem paga a fatura é opcional.
-- Só relaxa a restrição (expandir): a versão anterior da API continua gravando cartões com conta de pagamento.
-- Os três campos da conta de pagamento continuam vindo juntos (todos nulos ou todos preenchidos).
ALTER TABLE account DROP CONSTRAINT account_kind_fields_ck;
ALTER TABLE account ADD CONSTRAINT account_kind_fields_ck CHECK (
    CASE
        WHEN type = 'CREDIT_CARD' THEN opening_balance IS NULL
            AND credit_limit IS NOT NULL AND closing_day IS NOT NULL AND due_day IS NOT NULL
        ELSE opening_balance IS NOT NULL
            AND credit_limit IS NULL AND closing_day IS NULL AND due_day IS NULL
            AND payment_account_id IS NULL
        END);
ALTER TABLE account ADD CONSTRAINT account_payment_fields_ck CHECK (
    (payment_account_id IS NULL AND payment_visibility IS NULL AND payment_owner_id IS NULL)
        OR (payment_account_id IS NOT NULL AND payment_visibility IS NOT NULL AND payment_owner_id IS NOT NULL));
