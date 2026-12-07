import {
  type Category,
  type DomainError,
  dayLabel,
  err,
  inScope,
  isoDate,
  limitAlerts,
  limitAlertText,
  type MonthSummary,
  monthOf,
  ok,
  type Result,
  SUMMARY_SCOPE_LABELS,
  type SummaryScope,
  spendingShare,
  type Transaction,
  type YearMonth,
} from '@bruzfin/core';
import { useRouter } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { Avatar } from '../components/Avatar';
import { CategoryGlyph } from '../components/CategoryGlyph';
import { MonthSwitcher } from '../components/MonthSwitcher';
import { Screen } from '../components/Screen';
import { TransactionRow } from '../components/TransactionRow';
import { useCatalog } from '../hooks/useCatalog';
import { useConnection } from '../hooks/useConnection';
import { useRemote } from '../hooks/useRemote';
import { useSession } from '../hooks/useSession';

const SCOPES: readonly SummaryScope[] = ['HOUSEHOLD', 'MINE'];
const LATEST = 4;
const TOP_CATEGORIES = 5;

type Overview = {
  readonly summary: MonthSummary;
  readonly latest: readonly Transaction[];
};

/** Tela Início (Main): saldo do mês, entradas e saídas, gastos por categoria e últimos lançamentos. */
export function HomeScreen() {
  const session = useSession();
  const router = useRouter();
  const { theme } = useUnistyles();
  const { summary: summaries, transactions } = useDependencies();
  const today = isoDate(new Date());
  const [month, setMonth] = useState<YearMonth>(monthOf(today));
  const [scope, setScope] = useState<SummaryScope>('HOUSEHOLD');
  const catalog = useCatalog();
  const firstName = session?.user.name?.trim().split(/\s+/)[0];

  const load = useCallback(async (): Promise<Result<Overview, DomainError<string>>> => {
    const [summary, list] = await Promise.all([
      summaries.summary(month, scope),
      transactions.list({ month }),
    ]);
    if (!summary.ok) return err(summary.error);
    if (!list.ok) return err(list.error);
    return ok({ summary: summary.value, latest: inScope(list.value, scope).slice(0, LATEST) });
  }, [summaries, transactions, month, scope]);
  const { state, reload } = useRemote(load);
  const categories = catalog.state.status === 'ready' ? catalog.state.categories : [];

  return (
    <Screen
      title="Início"
      {...(firstName ? { subtitle: `Olá, ${firstName}` } : {})}
      headerRight={
        <Pressable
          testID="home-settings"
          accessibilityRole="button"
          accessibilityLabel="Configurações"
          hitSlop={4}
          onPress={() => router.push('/configuracoes')}
        >
          <Avatar label={session?.user.name ?? session?.user.email ?? ''} />
        </Pressable>
      }
    >
      <ScrollView contentContainerStyle={styles.content}>
        <MonthSwitcher
          month={month}
          current={monthOf(today)}
          onChange={setMonth}
          testIDPrefix="home-month"
        />
        <View style={styles.segments} accessibilityRole="radiogroup" accessibilityLabel="Mostrar">
          {SCOPES.map((option) => {
            const selected = scope === option;
            return (
              <Pressable
                key={option}
                testID={`home-scope-${option}`}
                accessibilityRole="radio"
                accessibilityState={{ selected, checked: selected }}
                onPress={() => setScope(option)}
                style={[styles.segment, selected && styles.segmentSelected]}
              >
                <Text style={[styles.segmentLabel, selected && styles.segmentLabelSelected]}>
                  {SUMMARY_SCOPE_LABELS[option]}
                </Text>
              </Pressable>
            );
          })}
        </View>

        {state.status === 'loading' ? (
          <ActivityIndicator
            color={theme.colors.brand600}
            accessibilityLabel="Carregando o resumo"
          />
        ) : null}
        {state.status === 'error' ? (
          <View style={styles.card}>
            <Text accessibilityRole="alert" style={styles.body}>
              {state.error.message}
            </Text>
            <Pressable
              testID="home-retry"
              accessibilityRole="button"
              onPress={() => void reload()}
              style={({ pressed }) => [styles.secondaryButton, pressed && styles.dimmed]}
            >
              <Text style={styles.secondaryLabel}>Tentar de novo</Text>
            </Pressable>
          </View>
        ) : null}
        {state.status === 'ready' ? (
          <Overview
            overview={state.value}
            categories={categories}
            today={today}
            onOpen={(id) => router.push({ pathname: '/nova-compra', params: { id } })}
            onNew={() => router.push('/nova-compra')}
            onCharts={() => router.push('/graficos')}
            onAll={() => router.push('/contas')}
          />
        ) : null}
      </ScrollView>
    </Screen>
  );
}

function Overview({
  overview: { summary, latest },
  categories,
  today,
  onOpen,
  onNew,
  onCharts,
  onAll,
}: {
  readonly overview: Overview;
  readonly categories: readonly Category[];
  readonly today: string;
  readonly onOpen: (id: string) => void;
  readonly onNew: () => void;
  readonly onCharts: () => void;
  readonly onAll: () => void;
}) {
  const { theme } = useUnistyles();
  const offline = !useConnection().online;
  const alerts = limitAlerts(summary);
  const top = summary.categories.slice(0, TOP_CATEGORIES);
  const balanceLabel = summary.balance.format({ sign: 'negative' });

  return (
    <>
      <View
        style={styles.hero}
        accessible
        accessibilityLabel={`Saldo do mês ${balanceLabel}, entradas mais ${summary.income.format()}, saídas menos ${summary.expense.format()}`}
      >
        <Text style={styles.heroCaption}>Saldo do mês</Text>
        <Text style={styles.heroValue} adjustsFontSizeToFit numberOfLines={1}>
          {balanceLabel}
        </Text>
        <View style={styles.heroRow}>
          <View style={styles.heroItem}>
            <Text style={styles.heroCaption}>Entradas</Text>
            <Text style={styles.heroAmount}>▲ + {summary.income.format()}</Text>
          </View>
          <View style={styles.heroItem}>
            <Text style={styles.heroCaption}>Saídas</Text>
            <Text style={styles.heroAmount}>▼ − {summary.expense.format()}</Text>
          </View>
        </View>
      </View>

      {alerts.map((c) => (
        <View
          key={c.categoryId}
          testID={`home-alert-${c.categoryId}`}
          style={[styles.alert, c.overLimit && styles.alertOver]}
          accessibilityRole="alert"
        >
          <Text style={styles.alertText}>{limitAlertText(c)}</Text>
        </View>
      ))}

      <View style={styles.sectionHeader}>
        <Text accessibilityRole="header" style={styles.sectionTitle}>
          Gastos por categoria
        </Text>
        <Pressable testID="home-charts" accessibilityRole="link" onPress={onCharts} hitSlop={8}>
          <Text style={styles.link}>Ver gráficos</Text>
        </Pressable>
      </View>
      <View style={styles.card}>
        {top.length === 0 ? (
          <Text style={styles.body}>Nenhum gasto neste mês.</Text>
        ) : (
          top.map((c) => {
            const share = spendingShare(summary, c);
            return (
              <View
                key={c.categoryId}
                style={styles.category}
                accessible
                accessibilityLabel={`${c.name}, ${c.spent.format()}${c.limitPercent === null ? '' : `, ${c.limitPercent}% do limite`}`}
              >
                <View style={styles.categoryLine}>
                  <CategoryGlyph icon={c.icon} color={theme.colors.brand600} size={18} />
                  <Text style={styles.categoryName} numberOfLines={1}>
                    {c.name}
                  </Text>
                  <Text style={styles.categoryValue}>{c.spent.format()}</Text>
                </View>
                <View style={styles.track}>
                  <View
                    style={[
                      styles.bar,
                      { width: `${Math.max(share * 100, 2)}%` },
                      c.nearLimit && styles.barAlert,
                    ]}
                  />
                </View>
              </View>
            );
          })
        )}
      </View>

      <View style={styles.sectionHeader}>
        <Text accessibilityRole="header" style={styles.sectionTitle}>
          Últimos lançamentos
        </Text>
        <Pressable testID="home-all" accessibilityRole="link" onPress={onAll} hitSlop={8}>
          <Text style={styles.link}>Ver todos</Text>
        </Pressable>
      </View>
      <View style={styles.card}>
        {latest.length === 0 ? (
          <>
            <Text style={styles.body}>Nenhum lançamento neste mês.</Text>
            <Pressable
              testID="home-new"
              accessibilityRole="button"
              accessibilityState={{ disabled: offline }}
              disabled={offline}
              onPress={onNew}
              style={({ pressed }) => [styles.primaryButton, (pressed || offline) && styles.dimmed]}
            >
              <Text style={styles.primaryLabel}>Lançar compra</Text>
            </Pressable>
          </>
        ) : (
          latest.map((t, index) => {
            const category = categories.find((c) => c.id === t.categoryId);
            const day = dayLabel(t.date, today).split(',')[0] ?? '';
            return (
              <TransactionRow
                key={t.id}
                transaction={t}
                category={category}
                meta={category ? `${category.name} · ${day}` : day}
                last={index === latest.length - 1}
                onPress={() => onOpen(t.id)}
              />
            );
          })
        )}
      </View>
    </>
  );
}

const styles = StyleSheet.create((theme) => ({
  content: {
    gap: theme.spacing[4],
    paddingBottom: theme.spacing[6],
  },
  segments: {
    flexDirection: 'row',
    padding: 4,
    gap: 4,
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
  },
  segmentSelected: {
    backgroundColor: theme.colors.brand600,
  },
  segmentLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  segmentLabelSelected: {
    color: theme.colors.onBrand,
  },
  hero: {
    padding: theme.spacing[4],
    gap: theme.spacing[1],
    borderRadius: theme.radius.lg,
    backgroundColor: theme.colors.brand600,
  },
  heroCaption: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.onBrand,
    opacity: 0.85,
  },
  heroValue: {
    fontFamily: theme.font('display', 700),
    fontSize: 32,
    lineHeight: 40,
    color: theme.colors.onBrand,
    fontVariant: ['tabular-nums'],
  },
  heroRow: {
    flexDirection: 'row',
    gap: theme.spacing[4],
    marginTop: theme.spacing[2],
  },
  heroItem: {
    flex: 1,
    gap: 2,
  },
  heroAmount: {
    fontFamily: theme.font('display', 700),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.onBrand,
    fontVariant: ['tabular-nums'],
  },
  alert: {
    padding: 12,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.gold500,
    backgroundColor: theme.colors.surface000,
  },
  alertOver: {
    borderColor: theme.colors.negative,
  },
  alertText: {
    fontFamily: theme.font('sans', 500),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  sectionHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  sectionTitle: {
    fontFamily: theme.font('display', 700),
    fontSize: 17,
    lineHeight: 24,
    color: theme.colors.ink,
  },
  link: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.brand600,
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
  body: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
    paddingVertical: theme.spacing[1],
  },
  category: {
    gap: 6,
    paddingVertical: 6,
  },
  categoryLine: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
  },
  categoryName: {
    flex: 1,
    fontFamily: theme.font('sans', 500),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  categoryValue: {
    fontFamily: theme.font('display', 700),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  track: {
    height: 6,
    borderRadius: 3,
    backgroundColor: theme.colors.brand100,
    overflow: 'hidden',
  },
  bar: {
    height: 6,
    borderRadius: 3,
    backgroundColor: theme.colors.brand600,
  },
  barAlert: {
    backgroundColor: theme.colors.gold500,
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
