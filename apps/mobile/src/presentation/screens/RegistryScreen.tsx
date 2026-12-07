import {
  CATEGORY_KIND_LABELS,
  CATEGORY_KINDS,
  type Category,
  type Merchant,
  merchantCountLabel,
  TAG_NAME_MAX_LENGTH,
  type Tag,
  tagUsageLabel,
} from '@bruzfin/core';
import { useRouter } from 'expo-router';
import { useCallback, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, TextInput, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { CategoryGlyph } from '../components/CategoryGlyph';
import { Icon } from '../components/icons';
import { Screen } from '../components/Screen';
import { type Catalog, useCatalog } from '../hooks/useCatalog';

type Section = 'categories' | 'merchants' | 'tags';

const SECTIONS: readonly { readonly id: Section; readonly label: string }[] = [
  { id: 'categories', label: 'Categorias' },
  { id: 'merchants', label: 'Estabelecimentos' },
  { id: 'tags', label: 'Tags' },
];

/** Tempo para o "Desfazer" da tag excluída; só depois a exclusão vai para a API. */
export const UNDO_TIMEOUT_MS = 5000;

/** Texto de apoio da categoria: estabelecimentos e limite mensal. */
export const categoryMeta = (category: Category): string =>
  category.monthlyLimit
    ? `${merchantCountLabel(category.merchantCount)} · limite ${category.monthlyLimit.format()}`
    : merchantCountLabel(category.merchantCount);

/** Texto de apoio do estabelecimento: categoria e tags padrão. */
export const merchantMeta = (merchant: Merchant, categories: readonly Category[]): string => {
  const category = categories.find((c) => c.id === merchant.categoryId)?.name ?? 'Sem categoria';
  return merchant.tags.length > 0
    ? `${category} · ${merchant.tags.map((t) => `#${t}`).join(' ')}`
    : category;
};

/** Aba Cadastros: categorias, estabelecimentos e tags do lar (App-Cadastros). */
export function RegistryScreen() {
  const { theme } = useUnistyles();
  const router = useRouter();
  const { state, reload } = useCatalog();
  const [section, setSection] = useState<Section>('categories');
  const [addingTag, setAddingTag] = useState(false);

  const add = () => {
    if (section === 'categories') router.push('/categoria');
    else if (section === 'merchants') router.push('/estabelecimento');
    else setAddingTag(true);
  };
  const addLabel =
    section === 'categories'
      ? 'Nova categoria'
      : section === 'merchants'
        ? 'Novo estabelecimento'
        : 'Nova tag';

  return (
    <Screen
      title="Cadastros"
      headerRight={
        state.status === 'ready' ? (
          <Pressable
            testID="registry-add"
            accessibilityRole="button"
            accessibilityLabel={addLabel}
            onPress={add}
            style={({ pressed }) => [styles.addButton, pressed && styles.dimmed]}
          >
            <Icon name="plus" color={theme.colors.onBrand} size={18} strokeWidth={2} />
            <Text style={styles.addLabel}>{section === 'merchants' ? 'Novo' : 'Nova'}</Text>
          </Pressable>
        ) : null
      }
    >
      <View style={styles.segments} accessibilityRole="tablist">
        {SECTIONS.map(({ id, label }) => {
          const selected = section === id;
          return (
            <Pressable
              key={id}
              testID={`registry-section-${id}`}
              accessibilityRole="tab"
              accessibilityState={{ selected }}
              onPress={() => {
                setSection(id);
                setAddingTag(false);
              }}
              style={[styles.segment, selected && styles.segmentSelected]}
            >
              <Text
                style={[styles.segmentLabel, selected && styles.segmentLabelSelected]}
                numberOfLines={1}
              >
                {label}
              </Text>
            </Pressable>
          );
        })}
      </View>

      {state.status === 'loading' ? (
        <ActivityIndicator
          color={theme.colors.brand600}
          accessibilityLabel="Carregando os cadastros"
        />
      ) : null}
      {state.status === 'error' ? (
        <View style={styles.card}>
          <Text accessibilityRole="alert" style={styles.body}>
            {state.error.message}
          </Text>
          <Pressable
            testID="registry-retry"
            accessibilityRole="button"
            onPress={() => void reload()}
            style={({ pressed }) => [styles.secondaryButton, pressed && styles.dimmed]}
          >
            <Text style={styles.secondaryLabel}>Tentar de novo</Text>
          </Pressable>
        </View>
      ) : null}
      {state.status === 'ready' ? (
        <ScrollView contentContainerStyle={styles.list} keyboardShouldPersistTaps="handled">
          {section === 'categories' ? <CategoryList categories={state.categories} /> : null}
          {section === 'merchants' ? <MerchantList catalog={state} /> : null}
          {section === 'tags' ? (
            <TagList
              tags={state.tags}
              adding={addingTag}
              onAdded={() => setAddingTag(false)}
              reload={reload}
            />
          ) : null}
        </ScrollView>
      ) : null}
    </Screen>
  );
}

function CategoryList({ categories }: { readonly categories: readonly Category[] }) {
  const router = useRouter();
  return (
    <>
      {CATEGORY_KINDS.map((kind) => {
        const items = categories.filter((c) => c.kind === kind);
        if (items.length === 0) return null;
        return (
          <View key={kind} style={styles.group}>
            <Text accessibilityRole="header" style={styles.groupTitle}>
              {CATEGORY_KIND_LABELS[kind]}
            </Text>
            <View style={styles.card}>
              {items.map((category, index) => (
                <Row
                  key={category.id}
                  testID={`category-${category.id}`}
                  icon={category.icon}
                  title={category.name}
                  meta={categoryMeta(category)}
                  last={index === items.length - 1}
                  onPress={() =>
                    router.push({ pathname: '/categoria', params: { id: category.id } })
                  }
                />
              ))}
            </View>
          </View>
        );
      })}
    </>
  );
}

function MerchantList({ catalog }: { readonly catalog: Catalog }) {
  const router = useRouter();
  if (catalog.merchants.length === 0) {
    return (
      <View style={styles.card}>
        <Text accessibilityRole="header" style={styles.cardTitle}>
          Nenhum estabelecimento ainda
        </Text>
        <Text style={styles.body}>
          Cadastre onde vocês compram com a categoria e as tags de sempre. O nome no extrato ajuda a
          reconhecer as compras na importação.
        </Text>
        <Pressable
          testID="merchants-add-first"
          accessibilityRole="button"
          onPress={() => router.push('/estabelecimento')}
          style={({ pressed }) => [styles.primaryButton, pressed && styles.dimmed]}
        >
          <Text style={styles.primaryLabel}>Adicionar estabelecimento</Text>
        </Pressable>
      </View>
    );
  }
  return (
    <View style={styles.card}>
      {catalog.merchants.map((merchant, index) => (
        <Row
          key={merchant.id}
          testID={`merchant-${merchant.id}`}
          icon="STORE"
          title={merchant.name}
          meta={merchantMeta(merchant, catalog.categories)}
          last={index === catalog.merchants.length - 1}
          onPress={() => router.push({ pathname: '/estabelecimento', params: { id: merchant.id } })}
        />
      ))}
    </View>
  );
}

function Row({
  testID,
  icon,
  title,
  meta,
  last,
  onPress,
}: {
  readonly testID: string;
  readonly icon: Category['icon'] | 'STORE';
  readonly title: string;
  readonly meta: string;
  readonly last: boolean;
  readonly onPress: () => void;
}) {
  const { theme } = useUnistyles();
  return (
    <Pressable
      testID={testID}
      accessibilityRole="button"
      accessibilityLabel={`${title}, ${meta}`}
      onPress={onPress}
      style={({ pressed }) => [styles.row, !last && styles.rowRule, pressed && styles.dimmed]}
    >
      <View style={styles.iconBox}>
        <CategoryGlyph icon={icon} color={theme.colors.brand600} />
      </View>
      <View style={styles.rowText}>
        <Text style={styles.rowTitle} numberOfLines={1}>
          {title}
        </Text>
        <Text style={styles.rowMeta} numberOfLines={1}>
          {meta}
        </Text>
      </View>
    </Pressable>
  );
}

/**
 * Tags com edição na própria linha. Excluir esconde a tag e mostra "Desfazer"; a exclusão só vai para a
 * API depois de {@link UNDO_TIMEOUT_MS} (ou ao sair da tela).
 */
function TagList({
  tags,
  adding,
  onAdded,
  reload,
}: {
  readonly tags: readonly Tag[];
  readonly adding: boolean;
  readonly onAdded: () => void;
  readonly reload: () => Promise<void>;
}) {
  const { catalog } = useDependencies();
  const [editing, setEditing] = useState<string | null>(null);
  const [pending, setPending] = useState<Tag | null>(null);
  const [error, setError] = useState<string | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const pendingRef = useRef<Tag | null>(null);

  const commit = useCallback(async () => {
    if (timer.current) clearTimeout(timer.current);
    timer.current = null;
    const tag = pendingRef.current;
    pendingRef.current = null;
    if (!tag) return;
    const result = await catalog.removeTag(tag.id);
    if (!result.ok) setError(result.error.message);
    await reload();
    setPending((current) => (current?.id === tag.id ? null : current));
  }, [catalog, reload]);

  // Saiu da tela com uma exclusão pendente: confirma na hora.
  useEffect(() => () => void commit(), [commit]);

  const remove = (tag: Tag) => {
    void commit();
    setEditing(null);
    setError(null);
    pendingRef.current = tag;
    setPending(tag);
    timer.current = setTimeout(() => void commit(), UNDO_TIMEOUT_MS);
  };

  const undo = () => {
    if (timer.current) clearTimeout(timer.current);
    timer.current = null;
    pendingRef.current = null;
    setPending(null);
  };

  const save = async (name: string, id?: string): Promise<string | null> => {
    const result = await catalog.saveTag(name, id);
    if (!result.ok) {
      return 'fields' in result.error
        ? (result.error.fields.name ?? result.error.message)
        : result.error.message;
    }
    setEditing(null);
    onAdded();
    await reload();
    return null;
  };

  const visible = tags.filter((t) => t.id !== pending?.id);

  return (
    <>
      {pending ? (
        <View style={styles.snackbar} accessibilityRole="alert" accessibilityLiveRegion="polite">
          <Text style={styles.snackbarText}>
            Tag excluída. Ela saiu dos estabelecimentos e lançamentos.
          </Text>
          <Pressable
            testID="tag-undo"
            accessibilityRole="button"
            onPress={undo}
            style={({ pressed }) => [styles.undo, pressed && styles.dimmed]}
          >
            <Text style={styles.undoLabel}>Desfazer</Text>
          </Pressable>
        </View>
      ) : null}
      {error ? (
        <Text accessibilityRole="alert" style={styles.error}>
          {error}
        </Text>
      ) : null}
      <View style={styles.card}>
        {adding ? (
          <TagEditor testID="tag-new" initial="" onSave={(name) => save(name)} onCancel={onAdded} />
        ) : null}
        {visible.length === 0 && !adding ? (
          <Text style={[styles.body, styles.emptyTags]}>
            Nenhuma tag ainda. Elas também nascem ao cadastrar um estabelecimento.
          </Text>
        ) : null}
        {visible.map((tag, index) =>
          editing === tag.id ? (
            <TagEditor
              key={tag.id}
              testID={`tag-edit-${tag.id}`}
              initial={tag.name}
              onSave={(name) => save(name, tag.id)}
              onCancel={() => setEditing(null)}
            />
          ) : (
            <View key={tag.id} style={[styles.row, index < visible.length - 1 && styles.rowRule]}>
              <View style={styles.rowText}>
                <Text style={styles.rowTitle} numberOfLines={1}>
                  #{tag.name}
                </Text>
                <Text style={styles.rowMeta}>{tagUsageLabel(tag.usage)}</Text>
              </View>
              <Pressable
                testID={`tag-rename-${tag.id}`}
                accessibilityRole="button"
                accessibilityLabel={`Renomear #${tag.name}`}
                onPress={() => setEditing(tag.id)}
                style={({ pressed }) => [styles.textAction, pressed && styles.dimmed]}
              >
                <Text style={styles.linkLabel}>Editar</Text>
              </Pressable>
              <Pressable
                testID={`tag-delete-${tag.id}`}
                accessibilityRole="button"
                accessibilityLabel={`Excluir #${tag.name}`}
                onPress={() => remove(tag)}
                style={({ pressed }) => [styles.textAction, pressed && styles.dimmed]}
              >
                <Text style={styles.dangerLabel}>Excluir</Text>
              </Pressable>
            </View>
          ),
        )}
      </View>
    </>
  );
}

function TagEditor({
  testID,
  initial,
  onSave,
  onCancel,
}: {
  readonly testID: string;
  readonly initial: string;
  readonly onSave: (name: string) => Promise<string | null>;
  readonly onCancel: () => void;
}) {
  const { theme } = useUnistyles();
  const [name, setName] = useState(initial);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const save = async () => {
    if (busy) return;
    setBusy(true);
    const problem = await onSave(name);
    setBusy(false);
    setError(problem);
  };

  return (
    <View style={styles.editor}>
      <View style={styles.editorRow}>
        <Text style={styles.hash}>#</Text>
        <TextInput
          testID={`${testID}-input`}
          accessibilityLabel="Nome da tag"
          value={name}
          autoFocus
          autoCapitalize="none"
          autoCorrect={false}
          maxLength={TAG_NAME_MAX_LENGTH + 10}
          placeholder="nova-tag"
          placeholderTextColor={theme.colors.inkMuted}
          onChangeText={(text) => {
            setName(text);
            setError(null);
          }}
          onSubmitEditing={() => void save()}
          style={[styles.editorInput, error !== null && styles.inputInvalid]}
        />
        <Pressable
          testID={`${testID}-save`}
          accessibilityRole="button"
          accessibilityLabel="Salvar tag"
          accessibilityState={{ disabled: busy, busy }}
          disabled={busy}
          onPress={() => void save()}
          style={({ pressed }) => [styles.saveTag, (pressed || busy) && styles.dimmed]}
        >
          <Text style={styles.addLabel}>Salvar</Text>
        </Pressable>
        <Pressable
          testID={`${testID}-cancel`}
          accessibilityRole="button"
          accessibilityLabel="Cancelar"
          onPress={onCancel}
          style={styles.cancelTag}
        >
          <Icon name="close" color={theme.colors.inkMuted} size={18} />
        </Pressable>
      </View>
      {error ? <Text style={styles.fieldError}>{error}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  addButton: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[1],
    paddingHorizontal: 14,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand600,
  },
  addLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.onBrand,
  },
  segments: {
    flexDirection: 'row',
    padding: 4,
    gap: 4,
    marginBottom: theme.spacing[4],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
  },
  segment: {
    flex: 1,
    minHeight: 44,
    borderRadius: theme.radius.sm,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 4,
  },
  segmentSelected: {
    backgroundColor: theme.colors.brand600,
  },
  segmentLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  segmentLabelSelected: {
    color: theme.colors.onBrand,
  },
  list: {
    gap: theme.spacing[4],
    paddingBottom: theme.spacing[6],
  },
  group: {
    gap: theme.spacing[2],
  },
  groupTitle: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  card: {
    borderRadius: theme.radius.lg,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
    paddingHorizontal: theme.spacing[4],
    paddingVertical: theme.spacing[2],
    gap: theme.spacing[2],
  },
  cardTitle: {
    fontFamily: theme.font('display', 700),
    fontSize: 17,
    lineHeight: 24,
    color: theme.colors.ink,
    paddingTop: theme.spacing[2],
  },
  body: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  emptyTags: {
    paddingVertical: theme.spacing[2],
  },
  row: {
    minHeight: 60,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: theme.spacing[2],
  },
  rowRule: {
    borderBottomWidth: 1,
    borderBottomColor: theme.colors.border,
  },
  iconBox: {
    width: 40,
    height: 40,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand100,
    alignItems: 'center',
    justifyContent: 'center',
  },
  rowText: {
    flex: 1,
    gap: 2,
  },
  rowTitle: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  rowMeta: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
    fontVariant: ['tabular-nums'],
  },
  textAction: {
    minHeight: 44,
    minWidth: 44,
    paddingHorizontal: theme.spacing[1],
    alignItems: 'center',
    justifyContent: 'center',
  },
  linkLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.brand600,
  },
  dangerLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.negative,
  },
  editor: {
    gap: 4,
    paddingVertical: theme.spacing[2],
  },
  editorRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
  },
  hash: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    color: theme.colors.inkMuted,
  },
  editorInput: {
    flex: 1,
    minHeight: 44,
    paddingHorizontal: 10,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    color: theme.colors.ink,
  },
  inputInvalid: {
    borderColor: theme.colors.negative,
  },
  saveTag: {
    minHeight: 44,
    paddingHorizontal: 12,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand600,
    alignItems: 'center',
    justifyContent: 'center',
  },
  cancelTag: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  fieldError: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.negative,
  },
  error: {
    fontFamily: theme.font('sans', 500),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.negative,
  },
  snackbar: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
    paddingLeft: theme.spacing[4],
    paddingRight: theme.spacing[1],
    minHeight: 52,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.ink,
  },
  snackbarText: {
    flex: 1,
    fontFamily: theme.font('sans', 400),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.surface000,
  },
  undo: {
    minHeight: 44,
    paddingHorizontal: 12,
    alignItems: 'center',
    justifyContent: 'center',
  },
  undoLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.gold500,
  },
  primaryButton: {
    minHeight: 48,
    marginBottom: theme.spacing[2],
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand600,
    alignItems: 'center',
    justifyContent: 'center',
  },
  primaryLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.onBrand,
  },
  secondaryButton: {
    minHeight: 44,
    paddingHorizontal: theme.spacing[4],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    alignItems: 'center',
    justifyContent: 'center',
  },
  secondaryLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  dimmed: {
    opacity: 0.7,
  },
}));
