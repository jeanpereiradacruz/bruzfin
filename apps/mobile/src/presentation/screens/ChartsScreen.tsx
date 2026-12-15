import {
  type Chart,
  type ChartError,
  type ChartResult,
  chartDescription,
  chartSubtitle,
  isEmptyChart,
  isoDate,
  monthOf,
  ok,
  type Result,
  type SummaryScope,
} from '@bruzfin/core';
import { useRouter } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { ChartView } from '../components/charts';
import { Icon } from '../components/icons';
import { ScopeSwitch } from '../components/ScopeSwitch';
import { Screen } from '../components/Screen';
import { useConnection } from '../hooks/useConnection';
import { useRemote } from '../hooks/useRemote';

type ChartCard = {
  readonly chart: Chart;
  readonly result: Result<ChartResult, ChartError>;
};

/** Aba Gráficos (App-Graficos): os gráficos do usuário, na ordem dele, com o filtro Lar · Só eu. */
export function ChartsScreen() {
  const router = useRouter();
  const { theme } = useUnistyles();
  const { charts } = useDependencies();
  const offline = !useConnection().online;
  const [scope, setScope] = useState<SummaryScope>('HOUSEHOLD');
  const current = monthOf(isoDate(new Date()));

  const load = useCallback(async (): Promise<Result<readonly ChartCard[], ChartError>> => {
    const list = await charts.list();
    if (!list.ok) return list;
    // Um gráfico que falha não esconde os outros: o erro aparece só no cartão dele.
    const cards = await Promise.all(
      list.value.map(async (chart) => ({ chart, result: await charts.data(chart.config, scope) })),
    );
    return ok(cards);
  }, [charts, scope]);
  const { state, reload } = useRemote(load);

  const create = () => router.push('/grafico');

  return (
    <Screen
      title="Gráficos"
      headerRight={
        <Pressable
          testID="charts-new"
          accessibilityRole="button"
          accessibilityLabel="Novo gráfico"
          accessibilityState={{ disabled: offline }}
          disabled={offline}
          onPress={create}
          style={({ pressed }) => [styles.addButton, (pressed || offline) && styles.dimmed]}
        >
          <Icon name="plus" color={theme.colors.onBrand} size={18} strokeWidth={2} />
          <Text style={styles.addLabel}>Novo gráfico</Text>
        </Pressable>
      }
    >
      <ScrollView contentContainerStyle={styles.content}>
        <ScopeSwitch scope={scope} onChange={setScope} testIDPrefix="charts-scope" />

        {state.status === 'loading' ? (
          <ActivityIndicator
            color={theme.colors.brand600}
            accessibilityLabel="Carregando os gráficos"
          />
        ) : null}
        {state.status === 'error' ? (
          <View style={styles.card}>
            <Text accessibilityRole="alert" style={styles.body}>
              {state.error.message}
            </Text>
            <Pressable
              testID="charts-retry"
              accessibilityRole="button"
              onPress={() => void reload()}
              style={({ pressed }) => [styles.secondaryButton, pressed && styles.dimmed]}
            >
              <Text style={styles.secondaryLabel}>Tentar de novo</Text>
            </Pressable>
          </View>
        ) : null}
        {state.status === 'ready'
          ? state.value.map(({ chart, result }) => (
              <View key={chart.id} testID={`chart-${chart.id}`} style={styles.card}>
                <View style={styles.cardHeader}>
                  <View style={styles.titles}>
                    <Text accessibilityRole="header" style={styles.cardTitle} numberOfLines={1}>
                      {chart.name}
                    </Text>
                    <Text style={styles.cardSubtitle}>{chartSubtitle(chart.config, current)}</Text>
                  </View>
                  <Pressable
                    testID={`chart-edit-${chart.id}`}
                    accessibilityRole="button"
                    accessibilityLabel={`Editar o gráfico ${chart.name}`}
                    accessibilityState={{ disabled: offline }}
                    disabled={offline}
                    hitSlop={8}
                    onPress={() => router.push({ pathname: '/grafico', params: { id: chart.id } })}
                    style={({ pressed }) => [
                      styles.iconButton,
                      (pressed || offline) && styles.dimmed,
                    ]}
                  >
                    <Icon name="edit" color={theme.colors.inkMuted} size={20} />
                  </Pressable>
                </View>
                {result.ok ? (
                  isEmptyChart(result.value) ? (
                    <Text
                      style={styles.empty}
                      accessibilityLabel={chartDescription(
                        chart.name,
                        chart.config,
                        current,
                        result.value,
                      )}
                    >
                      Sem lançamentos neste período
                    </Text>
                  ) : (
                    <View
                      testID={`chart-body-${chart.id}`}
                      accessible
                      accessibilityRole="image"
                      accessibilityLabel={chartDescription(
                        chart.name,
                        chart.config,
                        current,
                        result.value,
                      )}
                    >
                      <ChartView type={chart.config.type} result={result.value} />
                    </View>
                  )
                ) : (
                  <Text accessibilityRole="alert" style={styles.empty}>
                    {result.error.message}
                  </Text>
                )}
              </View>
            ))
          : null}
        {state.status === 'ready' ? (
          <Pressable
            testID="charts-create"
            accessibilityRole="button"
            accessibilityState={{ disabled: offline }}
            disabled={offline}
            onPress={create}
            style={({ pressed }) => [styles.createCard, (pressed || offline) && styles.dimmed]}
          >
            <Text style={styles.createTitle}>+ Criar gráfico</Text>
            <Text style={styles.createHint}>Escolha dados, agrupamento e tipo</Text>
          </Pressable>
        ) : null}
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create((theme) => ({
  content: {
    gap: theme.spacing[4],
    paddingBottom: theme.spacing[6],
  },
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
  card: {
    borderRadius: theme.radius.lg,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
    padding: theme.spacing[4],
    gap: theme.spacing[4],
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: theme.spacing[2],
  },
  titles: {
    flex: 1,
    gap: 2,
  },
  cardTitle: {
    fontFamily: theme.font('display', 700),
    fontSize: 17,
    lineHeight: 24,
    color: theme.colors.ink,
  },
  cardSubtitle: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  iconButton: {
    minWidth: 44,
    minHeight: 44,
    marginTop: -10,
    marginRight: -10,
    alignItems: 'center',
    justifyContent: 'center',
  },
  empty: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.inkMuted,
    paddingVertical: theme.spacing[4],
    textAlign: 'center',
  },
  body: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  createCard: {
    minHeight: 88,
    borderRadius: theme.radius.lg,
    borderWidth: 1.5,
    borderStyle: 'dashed',
    borderColor: theme.colors.inkMuted,
    alignItems: 'center',
    justifyContent: 'center',
    gap: 2,
    padding: theme.spacing[4],
  },
  createTitle: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.brand600,
  },
  createHint: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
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
