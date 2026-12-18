import { isoDate, Money, type Transaction } from '@bruzfin/core';
import { fireEvent, screen } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies, testCard, testChecking } from '../../test/fakeDependencies';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const today = isoDate(new Date());
const bakery = {
  id: 'merchant-bakery',
  name: 'Padaria Bom Grão',
  statementName: null,
  categoryId: 'cat-food',
  tags: ['padaria'],
};
const bread: Transaction = {
  id: 'tx-bread',
  accountId: testChecking.id,
  direction: 'OUT',
  amount: Money.fromCents(1290),
  description: 'Padaria Bom Grão',
  merchantId: 'merchant-bakery',
  categoryId: 'cat-food',
  date: '2026-11-02',
  tags: ['padaria'],
  createdByMe: true,
  shared: true,
};

const open = (url = '/nova-compra') => renderRouter('./src/app', { initialUrl: url });

describe('lançar compra ou entrada', () => {
  it('compra com estabelecimento cadastrado: preenche categoria e tags, e salva em centavos', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking, testCard],
      merchants: [bakery],
    });
    await open();

    expect(await screen.findByText('Nova compra')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByTestId('transaction-amount'), '12,90');
    await fireEvent.changeText(screen.getByTestId('transaction-description'), 'pada');
    await fireEvent.press(screen.getByRole('button', { name: 'Usar Padaria Bom Grão' }));
    expect(screen.getByTestId('transaction-category-cat-food')).toBeSelected();
    expect(screen.getByRole('button', { name: 'Remover #padaria' })).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByTestId('transaction-new-tag'), 'Café da Manhã');
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar tag' }));
    await fireEvent.press(screen.getByTestId(`transaction-account-${testCard.id}`));
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar compra' }));

    expect(mockFake.transactionsGateway.create).toHaveBeenCalledWith({
      accountId: testCard.id,
      direction: 'OUT',
      amount: Money.fromCents(1290),
      description: 'Padaria Bom Grão',
      merchantId: 'merchant-bakery',
      categoryId: 'cat-food',
      date: today,
      tags: ['padaria', 'cafe-da-manha'],
    });
  });

  it('entrada: só categorias de entrada e transferência; campos obrigatórios explicados', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    await open('/nova-compra?direction=IN');

    expect(await screen.findByText('Nova entrada')).toBeOnTheScreen();
    expect(screen.getByTestId('transaction-category-cat-salary')).toBeOnTheScreen();
    expect(screen.getByTestId('transaction-category-cat-transfer')).toBeOnTheScreen();
    expect(screen.queryByTestId('transaction-category-cat-food')).toBeNull();
    expect(screen.getByTestId(`transaction-account-${testChecking.id}`)).toBeSelected();

    await fireEvent.changeText(screen.getByTestId('transaction-date'), '31/02/2026');
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar entrada' }));

    expect(await screen.findByText('Informe o valor.')).toBeOnTheScreen();
    expect(screen.getByText('Informe a origem.')).toBeOnTheScreen();
    expect(screen.getByText('Escolha a categoria.')).toBeOnTheScreen();
    expect(screen.getByText('Data inválida. Use o formato 02/11/2026.')).toBeOnTheScreen();
    expect(mockFake.transactionsGateway.create).not.toHaveBeenCalled();
  });

  it('trocar para entrada solta a categoria de saída', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    await open();
    await fireEvent.press(await screen.findByTestId('transaction-category-cat-food'));
    await fireEvent.press(screen.getByTestId('transaction-direction-IN'));

    expect(screen.getByText('Nova entrada')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByTestId('transaction-amount'), '10');
    await fireEvent.changeText(screen.getByTestId('transaction-description'), 'Reembolso');
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar entrada' }));
    expect(await screen.findByText('Escolha a categoria.')).toBeOnTheScreen();
  });

  it('sem contas, convida a cadastrar a primeira', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await open();

    expect(await screen.findByText('Cadastre uma conta primeiro')).toBeOnTheScreen();
  });
});

describe('editar e excluir lançamento', () => {
  it('carrega, corrige o valor e a data', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      merchants: [bakery],
      transactions: [bread],
    });
    await open('/nova-compra?id=tx-bread');

    expect(await screen.findByText('Editar compra')).toBeOnTheScreen();
    expect(screen.getByDisplayValue('12,90')).toBeOnTheScreen();
    expect(screen.getByDisplayValue('02/11/2026')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByTestId('transaction-amount'), '15,00');
    await fireEvent.changeText(screen.getByTestId('transaction-date'), '1/11/2026');
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar alterações' }));

    expect(mockFake.transactionsGateway.update).toHaveBeenCalledWith(
      'tx-bread',
      expect.objectContaining({
        amount: Money.fromCents(1500),
        date: '2026-11-01',
        merchantId: 'merchant-bakery',
      }),
    );
  });

  it('excluir pede confirmação e avisa do saldo', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      transactions: [bread],
    });
    await open('/nova-compra?id=tx-bread');

    await fireEvent.press(await screen.findByRole('button', { name: 'Excluir compra' }));
    expect(
      screen.getByText('O saldo da conta será recalculado. Isso não pode ser desfeito.'),
    ).toBeOnTheScreen();
    expect(mockFake.transactionsGateway.remove).not.toHaveBeenCalled();
    await fireEvent.press(screen.getByTestId('transaction-delete-confirm'));

    expect(mockFake.transactionsGateway.remove).toHaveBeenCalledWith('tx-bread');
  });

  it('lançamento que não existe mais mostra o erro e tenta de novo', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    await open('/nova-compra?id=tx-sumiu');

    expect(await screen.findByRole('alert')).toHaveTextContent('Este lançamento não existe mais.');
    mockFake.transactionRows.push({ ...bread, id: 'tx-sumiu' });
    await fireEvent.press(screen.getByTestId('transaction-form-retry'));
    expect(await screen.findByText('Editar compra')).toBeOnTheScreen();
  });
});
