import { Money } from '@bruzfin/core';
import { fireEvent, screen } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies, testCard, testChecking } from '../../test/fakeDependencies';
import { accountAmount, accountFootnote } from './AccountsScreen';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const openAccounts = () => renderRouter('./src/app', { initialUrl: '/contas' });

describe('aba Contas', () => {
  it('sem contas, convida a criar a primeira e cria pelo formulário', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openAccounts();

    await fireEvent.press(await screen.findByTestId('accounts-add-first'));
    expect(await screen.findByText('Nova conta ou cartão')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByTestId('account-name'), '  Conta do banco ');
    await fireEvent.changeText(screen.getByTestId('account-balance'), '1.234,56');
    await fireEvent.press(screen.getByTestId('account-visibility-PRIVATE'));
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar conta' }));

    expect(mockFake.accountsGateway.create).toHaveBeenCalledWith({
      type: 'CHECKING',
      name: 'Conta do banco',
      visibility: 'PRIVATE',
      includeInTotal: true,
      balance: Money.fromCents(123456),
      card: null,
    });
    expect(
      await screen.findByLabelText('Conta do banco, saldo R$ 1.234,56, Conta corrente, Só minha'),
    ).toBeOnTheScreen();
  });

  it('mostra um card por conta e cartão, com saldo, limite e fechamento', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking, testCard],
    });
    await openAccounts();

    expect(await screen.findByText('R$ 5.420,18')).toBeOnTheScreen();
    expect(screen.getByText('R$ 5.000,00')).toBeOnTheScreen();
    expect(screen.getByText(/^Fecha em \d{2}\/\d{2}$/)).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Nova conta ou cartão' })).toBeOnTheScreen();
  });

  it('erro ao carregar mostra a mensagem e tenta de novo', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    mockFake.accountsGateway.list.mockResolvedValueOnce(
      mockFake.accountError('account.unavailable', 'Sem conexão.'),
    );
    await openAccounts();

    expect(await screen.findByRole('alert')).toHaveTextContent('Sem conexão.');
    await fireEvent.press(screen.getByTestId('accounts-retry'));
    expect(await screen.findByTestId('accounts-add-first')).toBeOnTheScreen();
  });
});

describe('formulário de conta ou cartão', () => {
  beforeEach(() => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking, testCard],
    });
  });

  it('edita a conta com os valores preenchidos e volta para a lista', async () => {
    await openAccounts();
    await fireEvent.press(await screen.findByTestId('account-acc-checking'));

    expect(await screen.findByText('Editar conta')).toBeOnTheScreen();
    expect(screen.getByTestId('account-balance')).toHaveDisplayValue('5.420,18');
    expect(screen.getByTestId('account-type-CREDIT_CARD')).toBeDisabled();
    await fireEvent.changeText(screen.getByTestId('account-name'), 'Conta da casa');
    await fireEvent.press(screen.getByTestId('account-type-SAVINGS'));
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar alterações' }));

    expect(mockFake.accountsGateway.update).toHaveBeenCalledWith(
      'acc-checking',
      expect.objectContaining({ type: 'SAVINGS', name: 'Conta da casa' }),
    );
    expect(await screen.findByText('Conta da casa')).toBeOnTheScreen();
  });

  it('cartão de outra pessoa: edita, mas a visibilidade fica travada', async () => {
    await renderRouter('./src/app', { initialUrl: '/conta?id=acc-card' });

    expect(await screen.findByText('Editar cartão')).toBeOnTheScreen();
    expect(screen.getByTestId('account-visibility-PRIVATE')).toBeDisabled();
    expect(screen.getByText('Só quem criou pode mudar a visibilidade.')).toBeOnTheScreen();
    expect(screen.getByTestId('account-credit-limit')).toHaveDisplayValue('5.000,00');
    expect(screen.getByTestId('account-payer-acc-checking')).toBeSelected();
    expect(screen.getByTestId('account-type-CHECKING')).toBeDisabled();
  });

  it('novo cartão: valida os campos antes de enviar e só oferece contas que podem pagar', async () => {
    const mine = {
      ...testChecking,
      id: 'acc-mine',
      name: 'Reserva',
      visibility: 'PRIVATE' as const,
    };
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking, testCard, mine],
    });
    await renderRouter('./src/app', { initialUrl: '/conta' });

    await fireEvent.press(await screen.findByTestId('account-type-CREDIT_CARD'));
    expect(screen.queryByTestId('account-payer-acc-mine')).toBeNull();
    expect(screen.queryByTestId('account-payer-acc-card')).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar cartão' }));

    expect(mockFake.accountsGateway.create).not.toHaveBeenCalled();
    expect(screen.getByText('Informe o limite do cartão.')).toBeOnTheScreen();
    expect(screen.getAllByText('Dia de 1 a 31.')).toHaveLength(2);
    expect(screen.getByTestId('account-payer-none')).toBeSelected();

    await fireEvent.press(screen.getByTestId('account-visibility-PRIVATE'));
    expect(screen.getByTestId('account-payer-acc-mine')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByTestId('account-name'), 'Cartão');
    await fireEvent.changeText(screen.getByTestId('account-credit-limit'), '3.000');
    await fireEvent.changeText(screen.getByTestId('account-closing-day'), '31');
    await fireEvent.changeText(screen.getByTestId('account-due-day'), '8');
    await fireEvent.press(screen.getByTestId('account-payer-acc-mine'));
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar cartão' }));

    expect(mockFake.accountsGateway.create).toHaveBeenCalledWith({
      type: 'CREDIT_CARD',
      name: 'Cartão',
      visibility: 'PRIVATE',
      includeInTotal: true,
      balance: null,
      card: {
        creditLimit: Money.fromCents(300000),
        closingDay: 31,
        dueDay: 8,
        paymentAccountId: 'acc-mine',
      },
    });
  });

  it('novo cartão sem conta pagadora', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [] });
    await renderRouter('./src/app', { initialUrl: '/conta' });

    await fireEvent.press(await screen.findByTestId('account-type-CREDIT_CARD'));
    await fireEvent.changeText(screen.getByTestId('account-name'), 'Cartão C6');
    await fireEvent.changeText(screen.getByTestId('account-credit-limit'), '5.000');
    await fireEvent.changeText(screen.getByTestId('account-closing-day'), '5');
    await fireEvent.changeText(screen.getByTestId('account-due-day'), '12');
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar cartão' }));

    expect(mockFake.accountsGateway.create).toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'CREDIT_CARD',
        card: {
          creditLimit: Money.fromCents(500000),
          closingDay: 5,
          dueDay: 12,
          paymentAccountId: null,
        },
      }),
    );
  });

  it('exclui depois de confirmar; recusa da API aparece na tela', async () => {
    mockFake.accountsGateway.remove.mockResolvedValueOnce(
      mockFake.accountError('account.pays-a-card', 'Esta conta paga a fatura de um cartão.'),
    );
    await renderRouter('./src/app', { initialUrl: '/conta?id=acc-checking' });

    await fireEvent.press(await screen.findByTestId('account-delete'));
    expect(screen.getByText('Excluir Conta corrente?')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('account-delete-confirm'));
    expect(await screen.findByText('Esta conta paga a fatura de um cartão.')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('account-delete'));
    await fireEvent.press(screen.getByTestId('account-delete-cancel'));
    expect(screen.queryByText('Excluir Conta corrente?')).toBeNull();
    await fireEvent.press(screen.getByTestId('account-delete'));
    await fireEvent.press(screen.getByTestId('account-delete-confirm'));
    expect(mockFake.accountsGateway.remove).toHaveBeenLastCalledWith('acc-checking');
  });

  it('conta que não existe mais mostra o aviso', async () => {
    await renderRouter('./src/app', { initialUrl: '/conta?id=sumiu' });
    expect(
      await screen.findByText('Esta conta não existe mais ou não está visível para você.'),
    ).toBeOnTheScreen();
  });
});

describe('textos do card', () => {
  it('cartão mostra o limite e o próximo fechamento; conta mostra saldo e tipo', () => {
    const today = new Date(2026, 10, 2);
    expect(accountFootnote(testCard, today)).toBe('Fecha em 10/11');
    expect(accountFootnote(testCard, new Date(2026, 10, 11))).toBe('Fecha em 10/12');
    expect(accountAmount(testCard)).toBe('R$ 5.000,00');
    expect(accountFootnote(testChecking, today)).toBe('Conta corrente');
    expect(accountAmount({ ...testChecking, balance: Money.fromCents(-1250) })).toBe('− R$ 12,50');
  });
});
