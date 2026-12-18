import type { Money } from '../money/money';

export type AccountType = 'CHECKING' | 'SAVINGS' | 'CREDIT_CARD' | 'CASH';

/** Compartilhada: todos do lar veem e editam. Só minha: só o dono. */
export type AccountVisibility = 'SHARED' | 'PRIVATE';

/** Na ordem do formulário. */
export const ACCOUNT_TYPES: readonly AccountType[] = ['CHECKING', 'SAVINGS', 'CREDIT_CARD', 'CASH'];

export const ACCOUNT_TYPE_LABELS: Readonly<Record<AccountType, string>> = {
  CHECKING: 'Conta corrente',
  SAVINGS: 'Poupança',
  CREDIT_CARD: 'Cartão de crédito',
  CASH: 'Dinheiro',
};

export const VISIBILITY_LABELS: Readonly<Record<AccountVisibility, string>> = {
  SHARED: 'Compartilhada',
  PRIVATE: 'Só minha',
};

export const ACCOUNT_NAME_MAX_LENGTH = 40;

export const isCardType = (type: AccountType): boolean => type === 'CREDIT_CARD';

/** Condições do cartão. Dias de 1 a 31; em meses mais curtos vale o último dia. */
export type CardTerms = {
  readonly creditLimit: Money;
  readonly closingDay: number;
  readonly dueDay: number;
  /** Opcional: o foco são as compras do cartão. */
  readonly paymentAccountId: string | null;
};

/** Conta (com saldo) ou cartão (com `card`), como o usuário a vê. */
export type Account = {
  readonly id: string;
  readonly type: AccountType;
  readonly name: string;
  readonly visibility: AccountVisibility;
  /** Só o dono troca a visibilidade. */
  readonly ownedByMe: boolean;
  /** Somar no saldo da tela Início. */
  readonly includeInTotal: boolean;
  /** Saldo atual; `null` no cartão. */
  readonly balance: Money | null;
  /** `null` fora do cartão. */
  readonly card: CardTerms | null;
};

/**
 * Contas que podem pagar a fatura de um cartão com esta visibilidade: só contas (não cartões) que todos
 * que veem o cartão também veem. Cartão compartilhado → contas compartilhadas; cartão "Só minha" →
 * compartilhadas ou minhas.
 */
export const paymentAccountOptions = (
  accounts: readonly Account[],
  cardVisibility: AccountVisibility,
): readonly Account[] =>
  accounts.filter(
    (a) =>
      !isCardType(a.type) &&
      (a.visibility === 'SHARED' || (cardVisibility === 'PRIVATE' && a.ownedByMe)),
  );
