import { err, ok, type Result } from '../../shared/result';
import { Money } from '../money/money';
import {
  ACCOUNT_NAME_MAX_LENGTH,
  type Account,
  type AccountType,
  type AccountVisibility,
  type CardTerms,
  isCardType,
} from './account';

/** O que o usuário digitou no formulário de conta ou cartão (valores em texto pt-BR). */
export type AccountFormInput = {
  readonly type: AccountType;
  readonly name: string;
  readonly visibility: AccountVisibility;
  readonly includeInTotal: boolean;
  /** Saldo atual (conta), ex.: "5.420,18" ou "−12,50". */
  readonly balance: string;
  /** Limite (cartão), ex.: "5.000,00". */
  readonly creditLimit: string;
  readonly closingDay: string;
  readonly dueDay: string;
  readonly paymentAccountId: string | null;
};

/** Formulário validado, pronto para a API. */
export type AccountDraft = {
  readonly type: AccountType;
  readonly name: string;
  readonly visibility: AccountVisibility;
  readonly includeInTotal: boolean;
  readonly balance: Money | null;
  readonly card: CardTerms | null;
};

export type AccountFormField =
  | 'name'
  | 'balance'
  | 'creditLimit'
  | 'closingDay'
  | 'dueDay'
  | 'paymentAccountId';

/** Mensagem em pt-BR por campo com problema. */
export type AccountFormErrors = Partial<Record<AccountFormField, string>>;

/** Abaixo de R$ 1 trilhão, como na API. */
const LIMIT_CENTS = 100_000_000_000_000;

export const emptyAccountForm = (type: AccountType = 'CHECKING'): AccountFormInput => ({
  type,
  name: '',
  visibility: 'SHARED',
  includeInTotal: true,
  balance: '',
  creditLimit: '',
  closingDay: '',
  dueDay: '',
  paymentAccountId: null,
});

/** "1.234,56" ou "−12,50", como o usuário digitaria. */
const amountText = (money: Money): string =>
  `${money.isNegative() ? '−' : ''}${money.format({ sign: 'never', symbol: false })}`;

/** Formulário preenchido com a conta, para editar. */
export const accountFormOf = (account: Account): AccountFormInput => ({
  type: account.type,
  name: account.name,
  visibility: account.visibility,
  includeInTotal: account.includeInTotal,
  balance: account.balance ? amountText(account.balance) : '',
  creditLimit: account.card ? amountText(account.card.creditLimit) : '',
  closingDay: account.card ? String(account.card.closingDay) : '',
  dueDay: account.card ? String(account.card.dueDay) : '',
  paymentAccountId: account.card?.paymentAccountId ?? null,
});

const parseAmount = (raw: string, required: string): Result<Money, string> => {
  if (raw.trim() === '') return err(required);
  const parsed = Money.parse(raw);
  if (!parsed.ok) return err(parsed.error.message);
  if (Math.abs(parsed.value.cents) >= LIMIT_CENTS) return err('Valor fora do limite permitido.');
  return ok(parsed.value);
};

const parseDay = (raw: string): number | null => {
  const text = raw.trim();
  if (!/^\d{1,2}$/.test(text)) return null;
  const day = Number(text);
  return day >= 1 && day <= 31 ? day : null;
};

/** Mesmas regras da API, com a mensagem no campo certo. */
export const validateAccountForm = (
  input: AccountFormInput,
): Result<AccountDraft, AccountFormErrors> => {
  const errors: AccountFormErrors = {};
  const name = input.name.trim().replace(/\s+/g, ' ');
  if (name.length === 0) errors.name = 'Dê um nome para identificar.';
  else if (name.length > ACCOUNT_NAME_MAX_LENGTH)
    errors.name = `Use no máximo ${ACCOUNT_NAME_MAX_LENGTH} caracteres.`;

  let balance: Money | null = null;
  let card: CardTerms | null = null;
  if (isCardType(input.type)) {
    const limit = parseAmount(input.creditLimit, 'Informe o limite do cartão.');
    if (!limit.ok) errors.creditLimit = limit.error;
    else if (!limit.value.isPositive()) errors.creditLimit = 'O limite precisa ser maior que zero.';
    const closingDay = parseDay(input.closingDay);
    if (closingDay === null) errors.closingDay = 'Dia de 1 a 31.';
    const dueDay = parseDay(input.dueDay);
    if (dueDay === null) errors.dueDay = 'Dia de 1 a 31.';
    if (!input.paymentAccountId) errors.paymentAccountId = 'Escolha a conta que paga a fatura.';
    if (limit.ok && closingDay !== null && dueDay !== null && input.paymentAccountId) {
      card = {
        creditLimit: limit.value,
        closingDay,
        dueDay,
        paymentAccountId: input.paymentAccountId,
      };
    }
  } else {
    const parsed = parseAmount(input.balance, 'Informe o saldo atual (pode ser 0).');
    if (parsed.ok) balance = parsed.value;
    else errors.balance = parsed.error;
  }

  if (Object.keys(errors).length > 0) return err(errors);
  return ok({
    type: input.type,
    name,
    visibility: input.visibility,
    includeInTotal: input.includeInTotal,
    balance,
    card,
  });
};
