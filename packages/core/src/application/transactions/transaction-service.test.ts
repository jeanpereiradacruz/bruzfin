import { describe, expect, it, vi } from 'vitest';
import type { Category } from '../../domain/catalog/catalog';
import { Money } from '../../domain/money/money';
import type { Transaction } from '../../domain/transactions/transaction';
import { emptyTransactionForm } from '../../domain/transactions/transaction-form';
import { ok } from '../../shared/result';
import type { TransactionGateway } from './ports';
import { TransactionService } from './transaction-service';

const FOOD: Category = {
  id: 'food',
  name: 'Alimentação',
  kind: 'EXPENSE',
  icon: 'FOOD',
  monthlyLimit: null,
  merchantCount: 0,
};
const SAVED: Transaction = {
  id: 't1',
  accountId: 'acc',
  direction: 'OUT',
  amount: Money.fromCents(1000),
  description: 'Loja',
  merchantId: null,
  categoryId: 'food',
  date: '2026-11-02',
  tags: [],
  createdByMe: true,
  shared: true,
};

const gateway = (): TransactionGateway => ({
  list: vi.fn(async () => ok([SAVED])),
  get: vi.fn(async () => ok(SAVED)),
  create: vi.fn(async () => ok(SAVED)),
  update: vi.fn(async () => ok(SAVED)),
  remove: vi.fn(async () => ok(undefined)),
});

describe('TransactionService', () => {
  const form = {
    ...emptyTransactionForm('2026-11-02', 'OUT', 'acc'),
    amount: '10',
    description: 'Loja',
    categoryId: 'food',
  };

  it('cria ou atualiza conforme o id', async () => {
    const g = gateway();
    const service = new TransactionService(g, () => '2026-11-02');
    await service.save(form, [FOOD]);
    await service.save(form, [FOOD], 't1');
    expect(g.create).toHaveBeenCalledWith(expect.objectContaining({ description: 'Loja' }));
    expect(g.update).toHaveBeenCalledWith('t1', expect.objectContaining({ categoryId: 'food' }));
  });

  it('não vai à rede com o formulário inválido; usa o "hoje" injetado para a data', async () => {
    const g = gateway();
    const service = new TransactionService(g, () => '2020-01-01');
    const result = await service.save(form, [FOOD]);
    expect(result.ok ? null : result.error).toMatchObject({
      code: 'transaction.invalid-form',
      fields: { date: 'Use uma data a partir de 2000 e até um ano à frente.' },
    });
    expect(g.create).not.toHaveBeenCalled();
  });
});
