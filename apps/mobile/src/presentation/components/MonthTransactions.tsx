import {
  type Account,
  type Direction,
  groupByDay,
  isoDate,
  listTotals,
  monthOf,
  type YearMonth,
} from '@bruzfin/core';
import { useRouter } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { useCatalog } from '../hooks/useCatalog';
import { useRemote } from '../hooks/useRemote';
import { MonthSwitcher } from './MonthSwitcher';
import { TransactionRow } from './TransactionRow';

type Filter = Direction | 'ALL';

const FILTERS: readonly { readonly id: Filter; readonly label: string }[] = [
  { id: 'OUT', label: 'Saídas' },
  { id: 'IN', label: 'Entradas' },
  { id: 'ALL', label: 'Todas' },
];

const countLabel = (n: number) => (n === 1 ? '1 lançamento' : `${n} lançamentos`);

/** Lançamentos do mês agrupados por dia, com filtro Saídas · Entradas · Todas (App-Contas). */
export function MonthTransactions({ accounts }: { readonly accounts: readonly Account[] }) {
  const router = useRouter();
  const { theme } = useUnistyles();
  const { transactions } = useDependencies();
  const today = isoDate(new Date());
  const [month, setMonth] = useState<YearMonth>(monthOf(today));
  const [filter, setFilter] = useState<Filter>('OUT');
  const catalog = useCatalog();
  const load = useCallback(() => transactions.list({ month }), [transactions, month]);
  const { state, reload } = useRemote(load);
  const categories = catalog.state.status === 'ready' ? catalog.state.categories : [];

  return (
    <View style={styles.section}>
      <MonthSwitcher
        month={month}
        current={monthOf(today)}
        onChange={setMonth}
        testIDPrefix="accounts-month"
      />
      <View style={styles.segments} accessibilityRole="tablist">
        {FILTERS.map(({ id, label }) => {
          const selected = filter === id;
          return (
            <Pressable
              key={id}
              testID={`accounts-filter-${id}`}
              accessibilityRole="tab"
              accessibilityState={{ selected }}
              onPress={() => setFilter(id)}
              style={[styles.segment, selected && styles.segmentSelected]}
            >
              <Text style={[styles.segmentLabel, selected && styles.segmentLabelSelected]}>
                {label}
              </Text>
            </Pressable>
          );
        })}
      </View>

      {state.status === 'loading' ? (
        <ActivityIndicator
          color={theme.colors.brand600}
          accessibilityLabel="Carregando os lançamentos"
        />
      ) : null}
      {state.status === 'error' ? (
        <View style={styles.card}>
          <Text accessibilityRole="alert" style={styles.body}>
            {state.error.message}
          </Text>
          <Pressable
            testID="accounts-transactions-retry"
            accessibilityRole="button"
            onPress={() => void reload()}
            style={({ pressed }) => [styles.secondaryButton, pressed && styles.dimmed]}
          >
            <Text style={styles.secondaryLabel}>Tentar de novo</Text>
          </Pressable>
        </View>
      ) : null}
      {state.status === 'ready'
        ? (() => {
            const list =
              filter === 'ALL' ? state.value : state.value.filter((t) => t.direction === filter);
            const totals = listTotals(list);
            const total =
              filter === 'OUT'
                ? `▼ − ${totals.out.format()}`
                : filter === 'IN'
                  ? `▲ + ${totals.in.format()}`
                  : `Saldo ${totals.net.format({ sign: 'negative' })}`;
            const days = groupByDay(list, today);
            return (
              <>
                <View style={styles.summary}>
                  <Text style={styles.count}>{countLabel(list.length)}</Text>
                  <Text
                    testID="accounts-transactions-total"
                    style={[
                      styles.total,
                      filter === 'OUT' && styles.negative,
                      filter === 'IN' && styles.positive,
                    ]}
                  >
                    {total}
                  </Text>
                </View>
                {days.length === 0 ? (
                  <View style={styles.card}>
                    <Text style={styles.body}>Nenhum lançamento por aqui neste mês.</Text>
                  </View>
                ) : (
                  days.map((day) => (
                    <View key={day.date} style={styles.day}>
                      <Text accessibilityRole="header" style={styles.dayLabel}>
                        {day.label}
                      </Text>
                      <View style={styles.card}>
                        {day.items.map((t, index) => {
                          const category = categories.find((c) => c.id === t.categoryId);
                          const account = accounts.find((a) => a.id === t.accountId);
                          return (
                            <TransactionRow
                              key={t.id}
                              transaction={t}
                              category={category}
                              meta={[category?.name, account?.name].filter(Boolean).join(' · ')}
                              last={index === day.items.length - 1}
                              onPress={() =>
                                router.push({ pathname: '/nova-compra', params: { id: t.id } })
                              }
                            />
                          );
                        })}
                      </View>
                    </View>
                  ))
                )}
              </>
            );
          })()
        : null}
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  section: {
    gap: theme.spacing[4],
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
  summary: {
    flexDirection: 'row',
    alignItems: 'baseline',
    justifyContent: 'space-between',
  },
  count: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  total: {
    fontFamily: theme.font('display', 700),
    fontSize: 16,
    lineHeight: 24,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  positive: {
    color: theme.colors.positive,
  },
  negative: {
    color: theme.colors.negative,
  },
  day: {
    gap: theme.spacing[2],
  },
  dayLabel: {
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
  body: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
    paddingVertical: theme.spacing[1],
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
