import { domainError, err, Money, ok, type ReviewItem } from '@bruzfin/core';
import { fireEvent, screen, waitFor } from '@testing-library/react-native';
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

const item = (changes: Partial<ReviewItem>): ReviewItem => ({
  id: 'r-1',
  accountId: 'acc-checking',
  origin: 'NOTIFICATION',
  direction: 'OUT',
  amount: Money.fromCents(4590),
  date: '2026-11-02',
  bankText: 'Compra aprovada em PADARIA BOM GRAO',
  suggestion: 'STATEMENT',
  merchantId: null,
  categoryId: 'cat-food',
  tags: [],
  duplicate: false,
  ...changes,
});

const open = (url = '/importar') => renderRouter('./src/app', { initialUrl: url });

describe('tela Importar', () => {
  it('envia o extrato reconhecido para a conta escolhida e mostra o resumo', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking, testCard],
    });
    mockFake.importsGateway.importFile.mockResolvedValueOnce(
      ok({ format: 'CSV', read: 10, added: 8, repeated: 2, duplicates: 1, skipped: 0 }),
    );
    await open('/importar?conta=acc-card');

    expect(
      await screen.findByText('Tudo revisado. Novas compras aparecem aqui.'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('import-account-acc-card')).toBeSelected();
    expect(screen.getByTestId('import-account-acc-card')).toHaveAccessibleName(
      /Cartão de crédito$/,
    );
    await fireEvent.press(screen.getByTestId('import-pick'));

    expect(await screen.findByText('Colunas: Data · Histórico · Valor')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('import-send'));

    expect(await screen.findByTestId('import-result')).toHaveProp(
      'accessibilityLabel',
      'extrato-novembro.csv, 8 compras para revisar · 1 parece repetida · 2 já tinham vindo',
    );
    expect(mockFake.importsGateway.importFile).toHaveBeenCalledWith(
      expect.objectContaining({ name: 'extrato-novembro.csv' }),
      'acc-card',
      null,
    );
    // A fila é recarregada depois da importação.
    await waitFor(() => expect(mockFake.importsGateway.pending).toHaveBeenCalledTimes(2));
  });

  it('planilha sem cabeçalho: pede as colunas antes de enviar', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    mockFake.importsGateway.preview.mockResolvedValueOnce(
      ok({
        format: 'CSV',
        columns: ['Coluna 1', 'Coluna 2', 'Coluna 3'],
        sample: [['02/11/2026', 'PADARIA', '-45,90']],
        mapping: null,
        rows: 1,
      }),
    );
    await open();
    await fireEvent.press(await screen.findByTestId('import-pick'));
    expect(
      await screen.findByText('Diga quais colunas têm a data, a descrição e o valor'),
    ).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('import-send'));
    expect(
      await screen.findByText('Escolha a coluna da data, da descrição e do valor.'),
    ).toBeOnTheScreen();
    expect(mockFake.importsGateway.importFile).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByTestId('import-column-date-0'));
    await fireEvent.press(screen.getByTestId('import-column-description-1'));
    await fireEvent.press(screen.getByTestId('import-column-amount-2'));
    await fireEvent.press(screen.getByTestId('import-send'));
    await waitFor(() =>
      expect(mockFake.importsGateway.importFile).toHaveBeenCalledWith(
        expect.anything(),
        'acc-checking',
        { date: 0, description: 1, amount: 2 },
      ),
    );
  });

  it('arquivo recusado pela API mostra a mensagem dela', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    mockFake.importsGateway.preview.mockResolvedValueOnce(
      err(domainError('import.file', 'Use um extrato em CSV, XLSX, XLS ou OFX.')),
    );
    await open();
    await fireEvent.press(await screen.findByTestId('import-pick'));
    expect(await screen.findByText('Use um extrato em CSV, XLSX, XLS ou OFX.')).toBeOnTheScreen();
  });

  it('fila: adiciona com a sugestão, escolhe a categoria quando falta e ignora', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      review: [
        item({ id: 'r-1' }),
        item({ id: 'r-2', categoryId: null, suggestion: 'NONE', bankText: 'MOBI*VIAGEM' }),
        item({ id: 'r-3', duplicate: true, bankText: 'MERCADO X' }),
      ],
    });
    await open();

    expect(await screen.findByText('Para revisar (3)')).toBeOnTheScreen();
    expect(screen.getAllByText('Sugestão: Alimentação')).toHaveLength(2);
    expect(screen.getByText('Sem sugestão: escolha a categoria')).toBeOnTheScreen();
    expect(
      screen.getByText('Parece já estar lançada. Adicione só se for outra compra.'),
    ).toBeOnTheScreen();
    expect(screen.getAllByText('▼ − R$ 45,90')).toHaveLength(3);

    await fireEvent.press(screen.getByTestId('review-r-2-add'));
    await fireEvent.press(await screen.findByTestId('review-r-2-category-cat-fun'));
    await waitFor(() =>
      expect(mockFake.importsGateway.confirm).toHaveBeenCalledWith('r-2', {
        categoryId: 'cat-fun',
      }),
    );

    await fireEvent.press(screen.getByTestId('review-r-1-add'));
    await waitFor(() => expect(mockFake.importsGateway.confirm).toHaveBeenCalledWith('r-1'));

    await fireEvent.press(screen.getByTestId('review-r-3-ignore'));
    expect(
      await screen.findByText('Tudo revisado. Novas compras aparecem aqui.'),
    ).toBeOnTheScreen();
    expect(mockFake.importsGateway.ignore).toHaveBeenCalledWith('r-3');
  });

  it('adicionar todos leva só os com sugestão e sem cara de repetido', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      review: [
        item({ id: 'r-1' }),
        item({ id: 'r-2' }),
        item({ id: 'r-3', duplicate: true }),
        item({ id: 'r-4', categoryId: null, suggestion: 'NONE' }),
      ],
    });
    await open();

    await fireEvent.press(await screen.findByTestId('review-add-all'));
    await waitFor(() =>
      expect(mockFake.importsGateway.confirmAll).toHaveBeenCalledWith(['r-1', 'r-2']),
    );
    expect(await screen.findByText('2 adicionadas.')).toBeOnTheScreen();
    expect(await screen.findByText('Para revisar (2)')).toBeOnTheScreen();
  });

  it('descrição digitada vai no lançamento; vazia fica com o padrão', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      review: [item({ id: 'r-1' }), item({ id: 'r-2', categoryId: null, suggestion: 'NONE' })],
    });
    await open();

    const field = await screen.findByTestId('review-r-1-description');
    expect(field.props.placeholder).toBe('Compra aprovada em PADARIA BOM GRAO');
    await fireEvent.changeText(field, '  Pão para o café da manhã  ');
    await fireEvent.press(screen.getByTestId('review-r-1-add'));
    await waitFor(() =>
      expect(mockFake.importsGateway.confirm).toHaveBeenCalledWith('r-1', {
        description: 'Pão para o café da manhã',
      }),
    );

    await fireEvent.changeText(screen.getByTestId('review-r-2-description'), 'Presente da sogra');
    await fireEvent.press(screen.getByTestId('review-r-2-add'));
    await fireEvent.press(await screen.findByTestId('review-r-2-category-cat-food'));
    await waitFor(() =>
      expect(mockFake.importsGateway.confirm).toHaveBeenCalledWith('r-2', {
        categoryId: 'cat-food',
        description: 'Presente da sogra',
      }),
    );
  });

  it('adicionar todos usa a descrição digitada em cada item', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      review: [item({ id: 'r-1' }), item({ id: 'r-2' }), item({ id: 'r-3' })],
    });
    await open();

    await fireEvent.changeText(await screen.findByTestId('review-r-2-description'), 'Remédio');
    await fireEvent.changeText(screen.getByTestId('review-r-3-description'), '   ');
    await fireEvent.press(screen.getByTestId('review-add-all'));

    await waitFor(() =>
      expect(mockFake.importsGateway.confirmAll).toHaveBeenCalledWith(['r-1', 'r-3']),
    );
    expect(mockFake.importsGateway.confirm).toHaveBeenCalledWith('r-2', { description: 'Remédio' });
    expect(await screen.findByText('3 adicionadas.')).toBeOnTheScreen();
  });

  it('Início avisa quantas compras esperam revisão e leva para Importar', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      review: [item({ id: 'r-1' }), item({ id: 'r-2' })],
    });
    await open('/');

    expect(await screen.findByText('2 compras para revisar')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('home-review'));
    expect(await screen.findByText('Planilha do banco')).toBeOnTheScreen();
  });
});
