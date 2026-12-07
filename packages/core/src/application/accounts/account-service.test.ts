import { describe, expect, it, vi } from 'vitest';
import type { Account } from '../../domain/accounts/account';
import { emptyAccountForm } from '../../domain/accounts/account-form';
import { Money } from '../../domain/money/money';
import { domainError } from '../../shared/domain-error';
import { err, ok } from '../../shared/result';
import { AccountService } from './account-service';
import type { AccountGateway } from './ports';

const saved: Account = {
  id: 'acc-1',
  type: 'CHECKING',
  name: 'Conta',
  visibility: 'SHARED',
  ownedByMe: true,
  includeInTotal: true,
  balance: Money.fromCents(1000),
  card: null,
};

const setup = () => {
  const gateway: AccountGateway = {
    list: vi.fn(async () => ok([saved])),
    create: vi.fn(async () => ok(saved)),
    update: vi.fn(async () => ok(saved)),
    remove: vi.fn(async () => ok(undefined)),
  };
  return { gateway, service: new AccountService(gateway) };
};

describe('AccountService', () => {
  it('sem id cria; com id altera, sempre com o formulário validado', async () => {
    const { gateway, service } = setup();
    const form = { ...emptyAccountForm(), name: ' Conta ', balance: '10' };

    expect(await service.save(form)).toEqual(ok(saved));
    await service.save(form, 'acc-1');

    const draft = expect.objectContaining({ name: 'Conta', balance: Money.fromCents(1000) });
    expect(gateway.create).toHaveBeenCalledWith(draft);
    expect(gateway.update).toHaveBeenCalledWith('acc-1', draft);
  });

  it('formulário inválido não vai à rede e devolve os erros por campo', async () => {
    const { gateway, service } = setup();

    const result = await service.save(emptyAccountForm());

    expect(result.ok).toBe(false);
    expect(!result.ok && result.error).toMatchObject({
      code: 'account.invalid-form',
      fields: { name: expect.any(String), balance: expect.any(String) },
    });
    expect(gateway.create).not.toHaveBeenCalled();
  });

  it('repassa a lista, a exclusão e os erros da API', async () => {
    const { gateway, service } = setup();
    vi.mocked(gateway.remove).mockResolvedValueOnce(
      err(domainError('account.pays-a-card', 'Esta conta paga a fatura de um cartão.')),
    );

    expect(await service.list()).toEqual(ok([saved]));
    expect(await service.remove('acc-1')).toMatchObject({
      ok: false,
      error: { code: 'account.pays-a-card' },
    });
  });
});
