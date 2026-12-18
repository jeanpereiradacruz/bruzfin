import {
  type Account,
  type AccountDraft,
  type AccountError,
  type AccountGateway,
  AccountService,
  AppLock,
  type AuthorizationMode,
  type CatalogError,
  type CatalogGateway,
  CatalogService,
  type Category,
  type CategoryDraft,
  type Chart,
  type ChartConfig,
  type ChartError,
  type ChartResult,
  ConnectionMonitor,
  chartMonths,
  domainError,
  err,
  type Household,
  type HouseholdError,
  type HouseholdInvite,
  type ImportError,
  type ImportFile,
  type ImportPreview,
  type ImportResult,
  InMemorySessionStore,
  isoDate,
  type Merchant,
  type MerchantDraft,
  Money,
  type MonthSummary,
  monthOf,
  ok,
  type Result,
  type ReviewChanges,
  type ReviewItem,
  type Session,
  type SignInError,
  type SummaryError,
  type SummaryScope,
  type Tag,
  type Transaction,
  type TransactionDraft,
  type TransactionError,
  type TransactionGateway,
  type TransactionQuery,
  TransactionService,
  type UnlockOutcome,
} from '@bruzfin/core';
import type { AppDependencies } from '../composition/dependencies';

export const testSession: Session = {
  tokens: { accessToken: 'access-token', expiresAt: 1_800_000_000_000 },
  user: {
    id: '019a0000-0000-7000-8000-000000000001',
    email: 'usuario@bruzfin.local',
    name: 'Usuário de Teste',
    household: {
      id: '019a0000-0000-7000-8000-0000000000a1',
      name: 'Lar de Usuário',
      role: 'OWNER',
    },
  },
};

export const testHousehold: Household = {
  id: '019a0000-0000-7000-8000-0000000000a1',
  name: 'Lar de Usuário',
  role: 'OWNER',
  members: [
    {
      id: testSession.user.id,
      email: 'usuario@bruzfin.local',
      name: 'Usuário de Teste',
      role: 'OWNER',
      joinedAt: '2026-11-27T12:00:00Z',
    },
  ],
};

export const otherHousehold: Household = {
  id: '019a0000-0000-7000-8000-0000000000b2',
  name: 'Casa da família',
  role: 'MEMBER',
  members: [
    {
      id: '019a0000-0000-7000-8000-000000000002',
      email: 'dona@bruzfin.local',
      name: 'Dona do Lar',
      role: 'OWNER',
      joinedAt: '2026-11-20T12:00:00Z',
    },
    {
      id: testSession.user.id,
      email: 'usuario@bruzfin.local',
      name: 'Usuário de Teste',
      role: 'MEMBER',
      joinedAt: '2026-11-27T13:00:00Z',
    },
  ],
};

export const testChecking: Account = {
  id: 'acc-checking',
  type: 'CHECKING',
  name: 'Conta corrente',
  visibility: 'SHARED',
  ownedByMe: true,
  includeInTotal: true,
  balance: Money.fromCents(542018),
  card: null,
};

export const testCard: Account = {
  id: 'acc-card',
  type: 'CREDIT_CARD',
  name: 'Cartão da casa',
  visibility: 'SHARED',
  ownedByMe: false,
  includeInTotal: true,
  balance: null,
  card: {
    creditLimit: Money.fromCents(500000),
    closingDay: 10,
    dueDay: 17,
    paymentAccountId: 'acc-checking',
  },
};

export const testInvite: HouseholdInvite = {
  code: 'ABCD-1230',
  expiresAt: Date.parse('2026-11-29T17:30:00Z'),
};

export const testCategories: readonly Category[] = [
  {
    id: 'cat-food',
    name: 'Alimentação',
    kind: 'EXPENSE',
    icon: 'FOOD',
    monthlyLimit: null,
    merchantCount: 0,
  },
  {
    id: 'cat-fun',
    name: 'Lazer',
    kind: 'EXPENSE',
    icon: 'FUN',
    monthlyLimit: null,
    merchantCount: 0,
  },
  {
    id: 'cat-salary',
    name: 'Salário',
    kind: 'INCOME',
    icon: 'WALLET',
    monthlyLimit: null,
    merchantCount: 0,
  },
  {
    id: 'cat-transfer',
    name: 'Transferência / fatura',
    kind: 'TRANSFER',
    icon: 'SWAP',
    monthlyLimit: null,
    merchantCount: 0,
  },
];

type SignInOutcome = 'success' | 'cancelled' | 'failed';

type FakeOptions = {
  /** Cadastros já existentes na "API" (por padrão, `testCategories` e nada mais). */
  categories?: readonly Category[];
  merchants?: readonly Merchant[];
  tags?: readonly Tag[];
  /** Lançamentos já existentes na "API". */
  transactions?: readonly Transaction[];
  /** Contas já cadastradas na "API". */
  accounts?: readonly Account[];
  /** Gráficos salvos do usuário na "API" (por padrão, os dois padrão). */
  charts?: readonly Chart[];
  /** Itens na fila "Para revisar". */
  review?: readonly ReviewItem[];
  /** Sessão já em memória antes de renderizar. */
  signedIn?: boolean;
  /** Sessão "salva no Keystore": aparece só depois do bootstrap. */
  restoredSession?: boolean;
  /** Bloqueio com biometria/PIN ligado. */
  appLockEnabled?: boolean;
  /** Resultado da biometria/PIN. */
  unlockOutcome?: UnlockOutcome;
  /** Aparelho tem biometria ou PIN configurado. */
  deviceAuthAvailable?: boolean;
};

/** Os dois gráficos que a API cria na primeira visita. */
export const testCharts: readonly Chart[] = [
  {
    id: 'chart-donut',
    name: 'Gastos por categoria',
    config: {
      type: 'DONUT',
      data: 'OUT',
      groupBy: 'CATEGORY',
      period: 'THIS_MONTH',
      from: null,
      to: null,
    },
  },
  {
    id: 'chart-bars',
    name: 'Entradas x saídas',
    config: {
      type: 'BAR',
      data: 'IN_OUT',
      groupBy: 'NONE',
      period: 'LAST_6_MONTHS',
      from: null,
      to: null,
    },
  },
];

/** Dependências falsas: login, sessão e bloqueio respondem com o desfecho pedido, sem navegador nem rede. */
export const createFakeDependencies = (
  outcome: SignInOutcome = 'success',
  options: FakeOptions = {},
) => {
  const sessionStore = new InMemorySessionStore();
  if (options.signedIn) sessionStore.save(testSession);

  const execute = jest.fn(
    async ({ mode: _mode }: { mode: AuthorizationMode }): Promise<Result<Session, SignInError>> => {
      if (outcome === 'cancelled') return err(domainError('auth.cancelled', 'Login cancelado.'));
      if (outcome === 'failed') {
        return err(
          domainError(
            'auth.failed',
            'Não foi possível entrar. Verifique sua conexão e tente novamente.',
          ),
        );
      }
      sessionStore.save(testSession);
      return ok(testSession);
    },
  );

  let lockEnabled = options.appLockEnabled ?? false;
  const authenticate = jest.fn(async (_prompt: string) => options.unlockOutcome ?? 'success');
  const appLock = new AppLock(
    {
      isEnabled: async () => lockEnabled,
      setEnabled: async (value) => {
        lockEnabled = value;
      },
    },
    { isAvailable: async () => options.deviceAuthAvailable ?? true, authenticate },
    () => sessionStore.current() !== null,
  );
  sessionStore.subscribe(() => {
    if (sessionStore.current() === null) appLock.release();
  });

  const signOut = jest.fn(async () => {
    sessionStore.clear('signed-out');
  });

  const bootstrap = jest.fn(async () => {
    if (options.restoredSession) sessionStore.save(testSession);
    await appLock.initialize();
  });

  const householdError = (code: HouseholdError['code'], message: string) =>
    err(domainError(code, message));
  const household = {
    load: jest.fn(async (): Promise<Result<Household, HouseholdError>> => ok(testHousehold)),
    rename: jest.fn(
      async (name: string): Promise<Result<Household, HouseholdError>> =>
        ok({ ...testHousehold, name: name.trim() }),
    ),
    createInvite: jest.fn(
      async (): Promise<Result<HouseholdInvite, HouseholdError>> => ok(testInvite),
    ),
    acceptInvite: jest.fn(
      async (_code: string): Promise<Result<Household, HouseholdError>> => ok(otherHousehold),
    ),
  };

  const accountRows: Account[] = [...(options.accounts ?? [])];
  let nextAccountId = 1;
  const fromDraft = (id: string, draft: AccountDraft): Account => ({
    id,
    type: draft.type,
    name: draft.name,
    visibility: draft.visibility,
    ownedByMe: true,
    includeInTotal: draft.includeInTotal,
    balance: draft.balance,
    card: draft.card,
  });
  /** Gateway em memória: as telas usam o `AccountService` de verdade (validação inclusa). */
  const accountsGateway = {
    list: jest.fn(
      async (): Promise<Result<readonly Account[], AccountError>> => ok([...accountRows]),
    ),
    create: jest.fn(async (draft: AccountDraft): Promise<Result<Account, AccountError>> => {
      const account = fromDraft(`acc-${nextAccountId++}`, draft);
      accountRows.push(account);
      return ok(account);
    }),
    update: jest.fn(
      async (id: string, draft: AccountDraft): Promise<Result<Account, AccountError>> => {
        const index = accountRows.findIndex((a) => a.id === id);
        const current = accountRows[index];
        if (!current) return err(domainError('account.not-found', 'Conta não encontrada.'));
        const account = { ...fromDraft(id, draft), ownedByMe: current.ownedByMe };
        accountRows[index] = account;
        return ok(account);
      },
    ),
    remove: jest.fn(async (id: string): Promise<Result<void, AccountError>> => {
      const index = accountRows.findIndex((a) => a.id === id);
      if (index >= 0) accountRows.splice(index, 1);
      return ok(undefined);
    }),
  } satisfies AccountGateway;
  const accountError = (code: AccountError['code'], message: string) =>
    err(domainError(code, message));

  const categoryRows: Category[] = [...(options.categories ?? testCategories)];
  const merchantRows: Merchant[] = [...(options.merchants ?? [])];
  const tagRows: Tag[] = [...(options.tags ?? [])];
  let nextCatalogId = 1;
  const catalogError = (code: CatalogError['code'], message: string) =>
    err(domainError(code, message));
  const usage = (name: string) => merchantRows.filter((m) => m.tags.includes(name)).length;
  const withUsage = () =>
    tagRows
      .map((t) => ({ ...t, usage: usage(t.name) }))
      .sort((a, b) => b.usage - a.usage || a.name.localeCompare(b.name));
  const withCounts = () =>
    categoryRows.map((c) => ({
      ...c,
      merchantCount: merchantRows.filter((m) => m.categoryId === c.id).length,
    }));
  const ensureTags = (names: readonly string[]) => {
    for (const name of names) {
      if (!tagRows.some((t) => t.name === name))
        tagRows.push({ id: `tag-${nextCatalogId++}`, name, usage: 0 });
    }
  };
  const categoryOf = (id: string, draft: CategoryDraft): Category => ({
    id,
    ...draft,
    merchantCount: merchantRows.filter((m) => m.categoryId === id).length,
  });
  const merchantOf = (id: string, draft: MerchantDraft): Merchant => ({ id, ...draft });
  /** Gateway em memória: as telas usam o `CatalogService` de verdade (validação inclusa). */
  const catalogGateway = {
    listCategories: jest.fn(
      async (): Promise<Result<readonly Category[], CatalogError>> => ok(withCounts()),
    ),
    createCategory: jest.fn(
      async (draft: CategoryDraft): Promise<Result<Category, CatalogError>> => {
        if (categoryRows.some((c) => c.name.toLowerCase() === draft.name.toLowerCase())) {
          return catalogError('catalog.name-taken', 'Já existe uma categoria com esse nome.');
        }
        const category = categoryOf(`cat-${nextCatalogId++}`, draft);
        categoryRows.push(category);
        return ok(category);
      },
    ),
    updateCategory: jest.fn(
      async (id: string, draft: CategoryDraft): Promise<Result<Category, CatalogError>> => {
        const index = categoryRows.findIndex((c) => c.id === id);
        if (index < 0) return catalogError('catalog.not-found', 'Categoria não encontrada.');
        const category = categoryOf(id, draft);
        categoryRows[index] = category;
        return ok(category);
      },
    ),
    removeCategory: jest.fn(
      async (id: string, moveTo: string): Promise<Result<void, CatalogError>> => {
        merchantRows.forEach((m, i) => {
          if (m.categoryId === id) merchantRows[i] = { ...m, categoryId: moveTo };
        });
        const index = categoryRows.findIndex((c) => c.id === id);
        if (index >= 0) categoryRows.splice(index, 1);
        return ok(undefined);
      },
    ),
    listMerchants: jest.fn(
      async (): Promise<Result<readonly Merchant[], CatalogError>> => ok([...merchantRows]),
    ),
    createMerchant: jest.fn(
      async (draft: MerchantDraft): Promise<Result<Merchant, CatalogError>> => {
        ensureTags(draft.tags);
        const merchant = merchantOf(`merchant-${nextCatalogId++}`, draft);
        merchantRows.push(merchant);
        return ok(merchant);
      },
    ),
    updateMerchant: jest.fn(
      async (id: string, draft: MerchantDraft): Promise<Result<Merchant, CatalogError>> => {
        const index = merchantRows.findIndex((m) => m.id === id);
        if (index < 0) return catalogError('catalog.not-found', 'Estabelecimento não encontrado.');
        ensureTags(draft.tags);
        const merchant = merchantOf(id, draft);
        merchantRows[index] = merchant;
        return ok(merchant);
      },
    ),
    removeMerchant: jest.fn(async (id: string): Promise<Result<void, CatalogError>> => {
      const index = merchantRows.findIndex((m) => m.id === id);
      if (index >= 0) merchantRows.splice(index, 1);
      return ok(undefined);
    }),
    listTags: jest.fn(async (): Promise<Result<readonly Tag[], CatalogError>> => ok(withUsage())),
    createTag: jest.fn(async (name: string): Promise<Result<Tag, CatalogError>> => {
      if (tagRows.some((t) => t.name === name)) {
        return catalogError('catalog.name-taken', 'Já existe uma tag com esse nome.');
      }
      const tag = { id: `tag-${nextCatalogId++}`, name, usage: 0 };
      tagRows.push(tag);
      return ok(tag);
    }),
    renameTag: jest.fn(async (id: string, name: string): Promise<Result<Tag, CatalogError>> => {
      const index = tagRows.findIndex((t) => t.id === id);
      const current = tagRows[index];
      if (!current) return catalogError('catalog.not-found', 'Tag não encontrada.');
      merchantRows.forEach((m, i) => {
        merchantRows[i] = { ...m, tags: m.tags.map((t) => (t === current.name ? name : t)) };
      });
      const tag = { ...current, name };
      tagRows[index] = tag;
      return ok({ ...tag, usage: usage(name) });
    }),
    removeTag: jest.fn(async (id: string): Promise<Result<void, CatalogError>> => {
      const index = tagRows.findIndex((t) => t.id === id);
      const current = tagRows[index];
      if (current) {
        tagRows.splice(index, 1);
        merchantRows.forEach((m, i) => {
          merchantRows[i] = { ...m, tags: m.tags.filter((t) => t !== current.name) };
        });
      }
      return ok(undefined);
    }),
  } satisfies CatalogGateway;

  const transactionRows: Transaction[] = [...(options.transactions ?? [])];
  let nextTransactionId = 1;
  const transactionError = (code: TransactionError['code'], message: string) =>
    err(domainError(code, message));
  const transactionOf = (id: string, draft: TransactionDraft): Transaction => ({
    id,
    ...draft,
    createdByMe: true,
    shared: true,
  });
  /** Gateway em memória: as telas usam o `TransactionService` de verdade (validação inclusa). */
  const transactionsGateway = {
    list: jest.fn(
      async (query: TransactionQuery): Promise<Result<readonly Transaction[], TransactionError>> =>
        ok(
          transactionRows
            .filter(
              (t) =>
                t.date.startsWith(query.month) &&
                (!query.accountId || t.accountId === query.accountId) &&
                (!query.direction || t.direction === query.direction),
            )
            .sort((a, b) => b.date.localeCompare(a.date)),
        ),
    ),
    get: jest.fn(async (id: string): Promise<Result<Transaction, TransactionError>> => {
      const found = transactionRows.find((t) => t.id === id);
      return found
        ? ok(found)
        : transactionError('transaction.not-found', 'Este lançamento não existe mais.');
    }),
    create: jest.fn(
      async (draft: TransactionDraft): Promise<Result<Transaction, TransactionError>> => {
        const transaction = transactionOf(`tx-${nextTransactionId++}`, draft);
        transactionRows.push(transaction);
        return ok(transaction);
      },
    ),
    update: jest.fn(
      async (
        id: string,
        draft: TransactionDraft,
      ): Promise<Result<Transaction, TransactionError>> => {
        const index = transactionRows.findIndex((t) => t.id === id);
        if (index < 0)
          return transactionError('transaction.not-found', 'Este lançamento não existe mais.');
        const transaction = transactionOf(id, draft);
        transactionRows[index] = transaction;
        return ok(transaction);
      },
    ),
    remove: jest.fn(async (id: string): Promise<Result<void, TransactionError>> => {
      const index = transactionRows.findIndex((t) => t.id === id);
      if (index >= 0) transactionRows.splice(index, 1);
      return ok(undefined);
    }),
  } satisfies TransactionGateway;

  /** Resumo calculado dos lançamentos em memória, como a API faria (transferências fora). */
  const summaryGateway = {
    summary: jest.fn(
      async (month: string, scope: SummaryScope): Promise<Result<MonthSummary, SummaryError>> => {
        const rows = transactionRows.filter(
          (t) => t.date.startsWith(month) && (scope === 'MINE' ? !t.shared : t.shared),
        );
        const kindOf = (id: string) => categoryRows.find((c) => c.id === id)?.kind;
        let income = Money.zero();
        let expense = Money.zero();
        const spent = new Map<string, Money>();
        for (const t of rows) {
          const kind = kindOf(t.categoryId);
          if (t.direction === 'IN' && kind === 'INCOME') income = income.add(t.amount);
          if (t.direction === 'OUT' && kind === 'EXPENSE') {
            expense = expense.add(t.amount);
            spent.set(t.categoryId, (spent.get(t.categoryId) ?? Money.zero()).add(t.amount));
          }
        }
        const categories = [...spent.entries()]
          .map(([id, value]) => {
            const c = categoryRows.find((row) => row.id === id);
            const limit = c?.monthlyLimit ?? null;
            const percent = limit ? Math.floor((value.cents * 100) / limit.cents) : null;
            return {
              categoryId: id,
              name: c?.name ?? id,
              icon: c?.icon ?? 'OTHER',
              spent: value,
              monthlyLimit: limit,
              limitPercent: percent,
              nearLimit: percent !== null && percent >= 80,
              overLimit: limit !== null && value.greaterThan(limit),
            };
          })
          .sort((a, b) => b.spent.cents - a.spent.cents);
        return ok({ month, scope, income, expense, balance: income.subtract(expense), categories });
      },
    ),
  };

  const chartRows: Chart[] = [...(options.charts ?? testCharts)];
  /** Números: por padrão, zeros em cada mês (os testes trocam com `mockImplementation`). */
  const chartsGateway = {
    list: jest.fn(async (): Promise<Result<readonly Chart[], ChartError>> => ok([...chartRows])),
    data: jest.fn(
      async (
        config: ChartConfig,
        _scope: SummaryScope,
      ): Promise<Result<ChartResult, ChartError>> => {
        const months = chartMonths(config, monthOf(isoDate(new Date())));
        return ok({
          months,
          series: [
            {
              key: 'out',
              label: 'Saídas',
              kind: 'EXPENSE',
              values: months.map(() => Money.zero()),
              total: Money.zero(),
            },
          ],
        });
      },
    ),
    create: jest.fn(
      async (name: string, config: ChartConfig): Promise<Result<Chart, ChartError>> => {
        const chart = { id: `chart-${chartRows.length + 1}`, name, config };
        chartRows.push(chart);
        return ok(chart);
      },
    ),
    update: jest.fn(
      async (id: string, name: string, config: ChartConfig): Promise<Result<Chart, ChartError>> => {
        const index = chartRows.findIndex((c) => c.id === id);
        if (index < 0) return err(domainError('chart.not-found', 'Este gráfico não existe mais.'));
        const chart = { id, name, config };
        chartRows[index] = chart;
        return ok(chart);
      },
    ),
    remove: jest.fn(async (id: string): Promise<Result<void, ChartError>> => {
      const index = chartRows.findIndex((c) => c.id === id);
      if (index >= 0) chartRows.splice(index, 1);
      return ok(undefined);
    }),
  };

  const reviewRows: ReviewItem[] = [...(options.review ?? [])];
  const takeOut = (id: string) => {
    const index = reviewRows.findIndex((r) => r.id === id);
    if (index >= 0) reviewRows.splice(index, 1);
  };
  /** Fila em memória; prévia e importação respondem uma planilha reconhecida (os testes trocam). */
  const importsGateway = {
    pending: jest.fn(
      async (): Promise<Result<readonly ReviewItem[], ImportError>> => ok([...reviewRows]),
    ),
    confirm: jest.fn(
      async (id: string, _changes?: ReviewChanges): Promise<Result<void, ImportError>> => {
        takeOut(id);
        return ok(undefined);
      },
    ),
    confirmAll: jest.fn(
      async (
        ids: readonly string[],
      ): Promise<Result<{ readonly confirmed: number; readonly skipped: number }, ImportError>> => {
        for (const id of ids) takeOut(id);
        return ok({ confirmed: ids.length, skipped: 0 });
      },
    ),
    ignore: jest.fn(async (id: string): Promise<Result<void, ImportError>> => {
      takeOut(id);
      return ok(undefined);
    }),
    preview: jest.fn(
      async (_file: ImportFile): Promise<Result<ImportPreview, ImportError>> =>
        ok({
          format: 'CSV',
          columns: ['Data', 'Histórico', 'Valor'],
          sample: [['02/11/2026', 'PADARIA', '-45,90']],
          mapping: { date: 0, description: 1, amount: 2 },
          rows: 1,
        }),
    ),
    importFile: jest.fn(
      async (
        _file: ImportFile,
        _accountId: string,
        _mapping: unknown,
      ): Promise<Result<ImportResult, ImportError>> =>
        ok({ format: 'CSV', read: 1, added: 1, repeated: 0, duplicates: 0, skipped: 0 }),
    ),
  };

  const pickFile = jest.fn(
    async (): Promise<ImportFile | null> => ({
      uri: 'file:///cache/extrato-novembro.csv',
      name: 'extrato-novembro.csv',
      mimeType: 'text/csv',
      size: 2048,
    }),
  );

  const connection = new ConnectionMonitor();

  const dependencies: AppDependencies = {
    sessionStore,
    signIn: { execute },
    signOut,
    appLock,
    household,
    accounts: new AccountService(accountsGateway),
    catalog: new CatalogService(catalogGateway),
    transactions: new TransactionService(transactionsGateway, () => isoDate(new Date())),
    summary: summaryGateway,
    charts: chartsGateway,
    imports: importsGateway,
    pickFile,
    connection,
    bootstrap,
  };
  return {
    dependencies,
    sessionStore,
    execute,
    signOut,
    appLock,
    authenticate,
    bootstrap,
    household,
    householdError,
    accountsGateway,
    accountRows,
    accountError,
    catalogGateway,
    categoryRows,
    merchantRows,
    tagRows,
    catalogError,
    transactionsGateway,
    transactionRows,
    transactionError,
    summaryGateway,
    chartsGateway,
    chartRows,
    importsGateway,
    reviewRows,
    pickFile,
    connection,
  };
};
