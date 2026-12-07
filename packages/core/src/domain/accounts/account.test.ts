import { describe, expect, it } from 'vitest';
import { Money } from '../money/money';
import { type Account, paymentAccountOptions } from './account';

const account = (overrides: Partial<Account>): Account => ({
  id: 'id',
  type: 'CHECKING',
  name: 'Conta',
  visibility: 'SHARED',
  ownedByMe: true,
  includeInTotal: true,
  balance: Money.zero(),
  card: null,
  ...overrides,
});

describe('paymentAccountOptions', () => {
  const sharedOfOther = account({ id: 'shared-other', ownedByMe: false });
  const mine = account({ id: 'mine', visibility: 'PRIVATE' });
  const cash = account({ id: 'cash', type: 'CASH' });
  const card = account({
    id: 'card',
    type: 'CREDIT_CARD',
    balance: null,
    card: {
      creditLimit: Money.fromCents(100),
      closingDay: 1,
      dueDay: 8,
      paymentAccountId: 'cash',
    },
  });
  const all = [sharedOfOther, mine, cash, card];

  it('cartão compartilhado: só contas compartilhadas, nunca cartões', () => {
    expect(paymentAccountOptions(all, 'SHARED').map((a) => a.id)).toEqual(['shared-other', 'cash']);
  });

  it('cartão "Só minha": compartilhadas e as minhas', () => {
    expect(paymentAccountOptions(all, 'PRIVATE').map((a) => a.id)).toEqual([
      'shared-other',
      'mine',
      'cash',
    ]);
  });
});
