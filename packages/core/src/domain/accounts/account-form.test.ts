import { describe, expect, it } from 'vitest';
import { Money } from '../money/money';
import type { Account } from './account';
import { accountFormOf, emptyAccountForm, validateAccountForm } from './account-form';

describe('validateAccountForm', () => {
  it('conta: nome normalizado e saldo em centavos, negativo permitido', () => {
    const result = validateAccountForm({
      ...emptyAccountForm('SAVINGS'),
      name: '  Reserva   da casa ',
      balance: '−1.234,56',
      creditLimit: 'ignorado',
    });

    expect(result).toEqual({
      ok: true,
      value: {
        type: 'SAVINGS',
        name: 'Reserva da casa',
        visibility: 'SHARED',
        includeInTotal: true,
        balance: Money.fromCents(-123456),
        card: null,
      },
    });
  });

  it('conta sem saldo, nome vazio ou longo: erro no campo certo', () => {
    expect(validateAccountForm(emptyAccountForm())).toEqual({
      ok: false,
      error: {
        name: 'Dê um nome para identificar.',
        balance: 'Informe o saldo atual (pode ser 0).',
      },
    });
    const long = validateAccountForm({ ...emptyAccountForm(), name: 'a'.repeat(41), balance: '0' });
    expect(long.ok ? null : long.error).toEqual({ name: 'Use no máximo 40 caracteres.' });
    const decimals = validateAccountForm({ ...emptyAccountForm(), name: 'X', balance: '1,234' });
    expect(decimals.ok ? null : decimals.error.balance).toBe('Use no máximo 2 casas decimais.');
    const huge = validateAccountForm({
      ...emptyAccountForm(),
      name: 'X',
      balance: '1.000.000.000.000,00',
    });
    expect(huge.ok ? null : huge.error.balance).toBe('Valor fora do limite permitido.');
  });

  it('cartão: limite, dias e conta pagadora; saldo descartado', () => {
    const result = validateAccountForm({
      ...emptyAccountForm('CREDIT_CARD'),
      name: 'Cartão',
      visibility: 'PRIVATE',
      balance: '999',
      creditLimit: 'R$ 5.000',
      closingDay: '10',
      dueDay: '17',
      paymentAccountId: 'acc-1',
    });

    expect(result.ok && result.value.balance).toBeNull();
    expect(result.ok && result.value.card).toEqual({
      creditLimit: Money.fromCents(500000),
      closingDay: 10,
      dueDay: 17,
      paymentAccountId: 'acc-1',
    });
  });

  it('cartão sem conta pagadora', () => {
    const result = validateAccountForm({
      ...emptyAccountForm('CREDIT_CARD'),
      name: 'Cartão',
      creditLimit: '5000',
      closingDay: '10',
      dueDay: '17',
    });

    expect(result.ok && result.value.card?.paymentAccountId).toBeNull();
  });

  it('cartão incompleto ou inválido: um erro por campo', () => {
    const result = validateAccountForm({
      ...emptyAccountForm('CREDIT_CARD'),
      name: 'Cartão',
      creditLimit: '0',
      closingDay: '32',
      dueDay: 'x',
    });

    expect(result).toEqual({
      ok: false,
      error: {
        creditLimit: 'O limite precisa ser maior que zero.',
        closingDay: 'Dia de 1 a 31.',
        dueDay: 'Dia de 1 a 31.',
      },
    });
  });
});

describe('accountFormOf', () => {
  it('preenche o formulário com valores no formato digitado e volta igual', () => {
    const card: Account = {
      id: 'c',
      type: 'CREDIT_CARD',
      name: 'Cartão',
      visibility: 'SHARED',
      ownedByMe: false,
      includeInTotal: false,
      balance: null,
      card: {
        creditLimit: Money.fromCents(123456),
        closingDay: 3,
        dueDay: 10,
        paymentAccountId: 'p',
      },
    };
    const form = accountFormOf(card);

    expect(form).toMatchObject({ creditLimit: '1.234,56', closingDay: '3', dueDay: '10' });
    const again = validateAccountForm(form);
    expect(again.ok && again.value.card).toEqual(card.card);

    const negative = accountFormOf({
      ...card,
      type: 'CHECKING',
      card: null,
      balance: Money.fromCents(-50),
    });
    expect(negative.balance).toBe('−0,50');
    const parsed = validateAccountForm(negative);
    expect(parsed.ok && parsed.value.balance).toEqual(Money.fromCents(-50));
  });
});
