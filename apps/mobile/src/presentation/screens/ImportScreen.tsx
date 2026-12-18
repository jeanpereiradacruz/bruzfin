import {
  ACCOUNT_TYPE_LABELS,
  type Account,
  type Category,
  COLUMN_ROLE_LABELS,
  type ColumnMapping,
  type ColumnRole,
  categoriesFor,
  columnOption,
  dayLabel,
  defaultDescription,
  IMPORT_MAX_BYTES,
  type ImportFile,
  type ImportPreview,
  type ImportResult,
  importSummary,
  isoDate,
  type Merchant,
  mappingError,
  needsMapping,
  REVIEW_DESCRIPTION_MAX,
  REVIEW_ORIGIN_LABELS,
  type ReviewItem,
  readyToAdd,
  reviewDescription,
  signedAmount,
  suggestionText,
} from '@bruzfin/core';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import {
  Choice,
  Field,
  FormError,
  FormHeader,
  formStyles,
  Input,
  PrimaryButton,
  SecondaryButton,
} from '../components/form';
import { Icon } from '../components/icons';
import { useAccounts } from '../hooks/useAccounts';
import { useCatalog } from '../hooks/useCatalog';
import { useConnection } from '../hooks/useConnection';
import { useRemote } from '../hooks/useRemote';

const ROLES: readonly ColumnRole[] = ['date', 'description', 'amount'];

/** Tela Importar: extrato do banco e a fila "Para revisar" (nada entra sem confirmação). */
export function ImportScreen() {
  const router = useRouter();
  const { conta } = useLocalSearchParams<{ conta?: string }>();
  const { imports } = useDependencies();
  const accounts = useAccounts();
  const catalog = useCatalog();
  const loadPending = useCallback(() => imports.pending(), [imports]);
  const { state: review, reload } = useRemote(loadPending);

  const accountList = accounts.state.status === 'ready' ? accounts.state.accounts : [];
  const categories = catalog.state.status === 'ready' ? catalog.state.categories : [];
  const merchants = catalog.state.status === 'ready' ? catalog.state.merchants : [];

  return (
    <View style={formStyles.container}>
      <FormHeader
        title="Importar"
        backLabel="Voltar"
        backTestID="import-back"
        onBack={() => router.back()}
      />
      <ScrollView contentContainerStyle={formStyles.content} keyboardShouldPersistTaps="handled">
        <StatementCard
          accounts={accountList}
          initialAccountId={conta ?? null}
          onImported={() => void reload()}
        />
        <ReviewSection
          state={review}
          accounts={accountList}
          categories={categories}
          merchants={merchants}
          onChanged={() => void reload()}
        />
      </ScrollView>
    </View>
  );
}

type Step =
  | { readonly kind: 'idle' }
  | { readonly kind: 'reading'; readonly file: ImportFile }
  | {
      readonly kind: 'ready';
      readonly file: ImportFile;
      readonly preview: ImportPreview;
      readonly mapping: Partial<ColumnMapping>;
    }
  | { readonly kind: 'done'; readonly file: ImportFile; readonly result: ImportResult };

function StatementCard({
  accounts,
  initialAccountId,
  onImported,
}: {
  readonly accounts: readonly Account[];
  readonly initialAccountId: string | null;
  readonly onImported: () => void;
}) {
  const { theme } = useUnistyles();
  const { imports, pickFile } = useDependencies();
  const online = useConnection().online;
  const [chosenAccount, setChosenAccount] = useState<string | null>(initialAccountId);
  const [step, setStep] = useState<Step>({ kind: 'idle' });
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  const accountId = accounts.find((a) => a.id === chosenAccount)?.id ?? accounts[0]?.id ?? null;
  const accountName = accounts.find((a) => a.id === accountId)?.name;

  const choose = async () => {
    setError(null);
    const file = await pickFile();
    if (!file) return;
    if (file.size !== null && file.size > IMPORT_MAX_BYTES) {
      setStep({ kind: 'idle' });
      setError('Envie um arquivo de até 2 MB.');
      return;
    }
    setStep({ kind: 'reading', file });
    const result = await imports.preview(file);
    if (!result.ok) {
      setStep({ kind: 'idle' });
      setError(result.error.message);
      return;
    }
    setStep({ kind: 'ready', file, preview: result.value, mapping: result.value.mapping ?? {} });
  };

  const send = async () => {
    if (step.kind !== 'ready' || !accountId || sending) return;
    const manual = needsMapping(step.preview);
    const problem = manual ? mappingError(step.mapping) : null;
    if (problem) {
      setError(problem);
      return;
    }
    setSending(true);
    setError(null);
    const result = await imports.importFile(
      step.file,
      accountId,
      manual ? (step.mapping as ColumnMapping) : null,
    );
    setSending(false);
    if (!result.ok) {
      setError(result.error.message);
      return;
    }
    setStep({ kind: 'done', file: step.file, result: result.value });
    onImported();
  };

  const setColumn = (role: ColumnRole, index: number) => {
    if (step.kind !== 'ready') return;
    setError(null);
    setStep({ ...step, mapping: { ...step.mapping, [role]: index } });
  };

  return (
    <View style={styles.card}>
      <View style={styles.cardHeader}>
        <Text accessibilityRole="header" style={styles.cardTitle}>
          Planilha do banco
        </Text>
        <Text style={styles.caption}>
          Exporte o extrato no app do seu banco e envie aqui. Aceita .csv, .xlsx e .ofx.
        </Text>
      </View>

      {accounts.length === 0 ? (
        <Text style={styles.caption}>Cadastre uma conta ou cartão para importar o extrato.</Text>
      ) : (
        <>
          {accounts.length > 1 ? (
            <Field label="Para qual conta">
              <View style={formStyles.grid}>
                {accounts.map((a) => (
                  <Choice
                    key={a.id}
                    testID={`import-account-${a.id}`}
                    label={a.name}
                    detail={ACCOUNT_TYPE_LABELS[a.type]}
                    selected={a.id === accountId}
                    onPress={() => setChosenAccount(a.id)}
                  />
                ))}
              </View>
            </Field>
          ) : null}

          {step.kind === 'ready' ? null : (
            <Pressable
              testID="import-pick"
              accessibilityRole="button"
              accessibilityLabel={`Escolher arquivo, para ${accountName ?? 'a conta'}`}
              accessibilityState={{ disabled: !online || step.kind === 'reading' }}
              disabled={!online || step.kind === 'reading'}
              onPress={() => void choose()}
              style={({ pressed }) => [styles.drop, (pressed || !online) && styles.dimmed]}
            >
              {step.kind === 'reading' ? (
                <ActivityIndicator
                  color={theme.colors.brand600}
                  accessibilityLabel="Lendo o arquivo"
                />
              ) : (
                <Icon name="upload" color={theme.colors.brand600} size={28} />
              )}
              <Text style={styles.dropLabel}>
                {step.kind === 'reading' ? 'Lendo o arquivo…' : 'Escolher arquivo'}
              </Text>
              <Text style={styles.caption}>Para qual conta: {accountName}</Text>
            </Pressable>
          )}
          {!online ? (
            <Text style={styles.caption}>
              Sem conexão com o servidor: importe quando ele voltar.
            </Text>
          ) : null}
        </>
      )}

      {step.kind === 'ready' ? (
        <>
          <FileRow
            file={step.file}
            format={step.preview.format}
            detail={
              step.preview.format === 'OFX'
                ? `${step.preview.rows} lançamentos no arquivo`
                : needsMapping(step.preview)
                  ? 'Diga quais colunas têm a data, a descrição e o valor'
                  : `Colunas: ${ROLES.map((r) => step.preview.columns[step.mapping[r] ?? -1]).join(' · ')}`
            }
          />
          {needsMapping(step.preview)
            ? ROLES.map((role) => (
                <Field key={role} label={COLUMN_ROLE_LABELS[role]}>
                  <View style={formStyles.options}>
                    {step.preview.columns.map((_, index) => (
                      <Choice
                        // biome-ignore lint/suspicious/noArrayIndexKey: a coluna é a posição
                        key={index}
                        testID={`import-column-${role}-${index}`}
                        label={columnOption(step.preview, index)}
                        selected={step.mapping[role] === index}
                        radio
                        onPress={() => setColumn(role, index)}
                      />
                    ))}
                  </View>
                </Field>
              ))
            : null}
          <FormError message={error} />
          <PrimaryButton
            testID="import-send"
            label="Enviar para revisar"
            busy={sending}
            onPress={() => void send()}
          />
          <SecondaryButton
            testID="import-cancel"
            label="Escolher outro arquivo"
            onPress={() => {
              setError(null);
              setStep({ kind: 'idle' });
            }}
          />
        </>
      ) : (
        <FormError message={error} />
      )}

      {step.kind === 'done' ? (
        <FileRow
          file={step.file}
          format={step.result.format}
          detail={importSummary(step.result)}
          testID="import-result"
        />
      ) : null}
    </View>
  );
}

function FileRow({
  file,
  format,
  detail,
  testID,
}: {
  readonly file: ImportFile;
  readonly format: string;
  readonly detail: string;
  readonly testID?: string;
}) {
  return (
    <View
      style={styles.fileRow}
      testID={testID}
      accessible
      accessibilityLabel={`${file.name}, ${detail}`}
    >
      <View style={styles.badge}>
        <Text style={styles.badgeText}>{format}</Text>
      </View>
      <View style={styles.flex}>
        <Text style={styles.strong} numberOfLines={1}>
          {file.name}
        </Text>
        <Text style={styles.caption}>{detail}</Text>
      </View>
    </View>
  );
}

function ReviewSection({
  state,
  accounts,
  categories,
  merchants,
  onChanged,
}: {
  readonly state: ReturnType<
    typeof useRemote<readonly ReviewItem[], { readonly message: string }>
  >['state'];
  readonly accounts: readonly Account[];
  readonly categories: readonly Category[];
  readonly merchants: readonly Merchant[];
  readonly onChanged: () => void;
}) {
  const { theme } = useUnistyles();
  const { imports } = useDependencies();
  const online = useConnection().online;
  const [bulkBusy, setBulkBusy] = useState(false);
  const [bulkMessage, setBulkMessage] = useState<string | null>(null);
  // Descrições digitadas ficam aqui para o "Adicionar todos" também usá-las.
  const [descriptions, setDescriptions] = useState<Readonly<Record<string, string>>>({});
  const items = state.status === 'ready' ? state.value : [];
  const ready = items.filter(readyToAdd);
  const today = isoDate(new Date());

  const addAll = async () => {
    if (bulkBusy) return;
    setBulkBusy(true);
    setBulkMessage(null);
    // Com descrição digitada, um a um (o lote só leva a sugestão); o resto vai no lote.
    const described = ready.filter((i) => reviewDescription(descriptions[i.id]) !== null);
    const plain = ready.filter((i) => !described.includes(i));
    let confirmed = 0;
    let skipped = 0;
    let failure: string | null = null;
    for (const item of described) {
      const description = reviewDescription(descriptions[item.id]) ?? undefined;
      const one = await imports.confirm(item.id, description ? { description } : undefined);
      if (one.ok) confirmed += 1;
      else skipped += 1;
    }
    if (plain.length > 0) {
      const result = await imports.confirmAll(plain.map((i) => i.id));
      if (result.ok) {
        confirmed += result.value.confirmed;
        skipped += result.value.skipped;
      } else {
        failure = result.error.message;
      }
    }
    setBulkBusy(false);
    if (failure && confirmed === 0) {
      setBulkMessage(failure);
      return;
    }
    setBulkMessage(
      skipped > 0
        ? `${confirmed} adicionada${confirmed === 1 ? '' : 's'}; ${skipped} continua${skipped === 1 ? '' : 'm'} para revisar.`
        : `${confirmed} adicionada${confirmed === 1 ? '' : 's'}.`,
    );
    onChanged();
  };

  return (
    <View style={styles.card}>
      <View style={styles.sectionHeader}>
        <Text accessibilityRole="header" style={styles.strongSmall}>
          Para revisar{state.status === 'ready' ? ` (${items.length})` : ''}
        </Text>
        <Text style={styles.caption}>Nada entra sem sua confirmação</Text>
      </View>

      {state.status === 'loading' ? (
        <ActivityIndicator color={theme.colors.brand600} accessibilityLabel="Carregando a fila" />
      ) : null}
      {state.status === 'error' ? (
        <Text accessibilityRole="alert" style={styles.caption}>
          {state.error.message}
        </Text>
      ) : null}
      {state.status === 'ready' && items.length === 0 ? (
        <Text style={styles.empty}>Tudo revisado. Novas compras aparecem aqui.</Text>
      ) : null}

      {ready.length > 1 ? (
        <PrimaryButton
          testID="review-add-all"
          label={`Adicionar todos com sugestão (${ready.length})`}
          busy={bulkBusy}
          onPress={() => void addAll()}
        />
      ) : null}
      {bulkMessage ? (
        <Text accessibilityRole="alert" style={styles.caption}>
          {bulkMessage}
        </Text>
      ) : null}

      {items.map((item) => (
        <ReviewCard
          key={item.id}
          item={item}
          accountName={accounts.find((a) => a.id === item.accountId)?.name ?? null}
          categories={categories}
          merchants={merchants}
          today={today}
          online={online}
          description={descriptions[item.id] ?? ''}
          onDescription={(text) => setDescriptions((current) => ({ ...current, [item.id]: text }))}
          onChanged={onChanged}
        />
      ))}
    </View>
  );
}

function ReviewCard({
  item,
  accountName,
  categories,
  merchants,
  today,
  online,
  description,
  onDescription,
  onChanged,
}: {
  readonly item: ReviewItem;
  readonly accountName: string | null;
  readonly categories: readonly Category[];
  readonly merchants: readonly Merchant[];
  readonly today: string;
  readonly online: boolean;
  readonly description: string;
  readonly onDescription: (text: string) => void;
  readonly onChanged: () => void;
}) {
  const { theme } = useUnistyles();
  const { imports } = useDependencies();
  const typed = reviewDescription(description);
  const withDescription = (changes: { readonly categoryId?: string }) =>
    typed ? { ...changes, description: typed } : changes;
  const [choosing, setChoosing] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const income = item.direction === 'IN';
  const amount = signedAmount(item);
  const meta = [REVIEW_ORIGIN_LABELS[item.origin], dayLabel(item.date, today), accountName]
    .filter(Boolean)
    .join(' · ');

  const finish = async (run: () => ReturnType<typeof imports.ignore>) => {
    if (busy) return;
    setBusy(true);
    setError(null);
    const result = await run();
    setBusy(false);
    if (result.ok) {
      onChanged();
      return;
    }
    setError(result.error.message);
    // Outro membro já decidiu ou o item sumiu: a lista atualizada mostra.
    if (
      result.error.code === 'import.already-decided' ||
      result.error.code === 'import.not-found'
    ) {
      onChanged();
    }
  };

  const add = () => {
    if (item.categoryId === null) {
      setChoosing(true);
      return;
    }
    const changes = withDescription({});
    void finish(() =>
      Object.keys(changes).length > 0
        ? imports.confirm(item.id, changes)
        : imports.confirm(item.id),
    );
  };

  const disabled = busy || !online;

  return (
    <View style={styles.item} testID={`review-${item.id}`}>
      <View style={styles.itemTop}>
        <Icon
          name={item.origin === 'NOTIFICATION' ? 'bell' : 'file'}
          color={theme.colors.inkMuted}
          size={18}
        />
        <View style={styles.flex}>
          <Text style={styles.caption}>{meta}</Text>
          <Text style={styles.body}>{item.bankText}</Text>
          <Text
            style={[styles.amount, income ? styles.positive : styles.negative]}
            accessibilityLabel={`${income ? 'entrada' : 'saída'} ${amount}`}
          >
            {income ? '▲' : '▼'} {amount}
          </Text>
          <Text style={styles.caption}>{suggestionText(item, merchants, categories)}</Text>
          {item.duplicate ? (
            <Text style={styles.warning}>
              Parece já estar lançada. Adicione só se for outra compra.
            </Text>
          ) : null}
        </View>
      </View>

      <Field label="Descrição" optional="(opcional)" hint="Para lembrar depois o que foi a compra.">
        <Input
          testID={`review-${item.id}-description`}
          accessibilityLabel={`Descrição de ${item.bankText}`}
          value={description}
          maxLength={REVIEW_DESCRIPTION_MAX}
          placeholder={defaultDescription(item, merchants)}
          editable={!busy}
          onChangeText={onDescription}
          invalid={false}
        />
      </Field>

      {choosing ? (
        <Field label="Categoria">
          <View style={formStyles.grid}>
            {categoriesFor(categories, item.direction).map((c) => (
              <Choice
                key={c.id}
                testID={`review-${item.id}-category-${c.id}`}
                label={c.name}
                selected={false}
                disabled={disabled}
                onPress={() =>
                  void finish(() => imports.confirm(item.id, withDescription({ categoryId: c.id })))
                }
              />
            ))}
          </View>
        </Field>
      ) : null}
      {error ? (
        <Text accessibilityRole="alert" style={styles.error}>
          {error}
        </Text>
      ) : null}

      <View style={styles.actions}>
        <Pressable
          testID={`review-${item.id}-ignore`}
          accessibilityRole="button"
          accessibilityLabel={`Ignorar ${item.bankText}`}
          accessibilityState={{ disabled }}
          disabled={disabled}
          onPress={() => void finish(() => imports.ignore(item.id))}
          style={({ pressed }) => [styles.ghost, (pressed || disabled) && styles.dimmed]}
        >
          <Text style={styles.ghostLabel}>Ignorar</Text>
        </Pressable>
        <Pressable
          testID={`review-${item.id}-add`}
          accessibilityRole="button"
          accessibilityLabel={choosing ? 'Escolha a categoria acima' : `Adicionar ${item.bankText}`}
          accessibilityState={{ disabled: disabled || choosing, busy }}
          disabled={disabled || choosing}
          onPress={add}
          style={({ pressed }) => [
            styles.solid,
            (pressed || disabled || choosing) && styles.dimmed,
          ]}
        >
          {busy ? (
            <ActivityIndicator color={theme.colors.onBrand} />
          ) : (
            <Text style={styles.solidLabel}>Adicionar</Text>
          )}
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  card: {
    backgroundColor: theme.colors.surface000,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: theme.radius.lg,
    padding: theme.spacing[4],
    gap: 12,
  },
  cardHeader: {
    gap: 2,
  },
  cardTitle: {
    ...theme.typography.heading2,
    color: theme.colors.ink,
  },
  sectionHeader: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'space-between',
    alignItems: 'baseline',
    gap: theme.spacing[2],
  },
  caption: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  body: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  strong: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  strongSmall: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  empty: {
    paddingVertical: theme.spacing[4],
    textAlign: 'center',
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.inkMuted,
  },
  drop: {
    alignItems: 'center',
    gap: theme.spacing[2],
    paddingVertical: 20,
    paddingHorizontal: theme.spacing[4],
    borderRadius: theme.radius.md,
    borderWidth: 1.5,
    borderStyle: 'dashed',
    borderColor: theme.colors.inkMuted,
  },
  dropLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.brand600,
  },
  fileRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingTop: 4,
  },
  badge: {
    width: 36,
    height: 36,
    borderRadius: theme.radius.sm,
    backgroundColor: theme.colors.brand100,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: {
    fontFamily: theme.font('sans', 700),
    fontSize: 10,
    color: theme.colors.brand600,
  },
  flex: {
    flex: 1,
    minWidth: 0,
    gap: 2,
  },
  item: {
    gap: 10,
    padding: 12,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.surface100,
  },
  itemTop: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 10,
  },
  amount: {
    fontFamily: theme.font('display', 700),
    fontSize: 15,
    lineHeight: 22,
    fontVariant: ['tabular-nums'],
  },
  positive: {
    color: theme.colors.positive,
  },
  negative: {
    color: theme.colors.negative,
  },
  warning: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  error: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.negative,
  },
  actions: {
    flexDirection: 'row',
    gap: theme.spacing[2],
  },
  ghost: {
    flex: 1,
    minHeight: 44,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    alignItems: 'center',
    justifyContent: 'center',
  },
  ghostLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  solid: {
    flex: 1,
    minHeight: 44,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand600,
    alignItems: 'center',
    justifyContent: 'center',
  },
  solidLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.onBrand,
  },
  dimmed: {
    opacity: 0.6,
  },
}));
