import {
  CHART_DATA_LABELS,
  CHART_DATA_OPTIONS,
  CHART_GROUPING_LABELS,
  CHART_GROUPINGS,
  CHART_NAME_MAX_LENGTH,
  CHART_PERIOD_LABELS,
  CHART_PERIODS,
  CHART_TYPE_LABELS,
  CHART_TYPES,
  type Chart,
  type ChartError,
  type ChartFormErrors,
  type ChartFormInput,
  type ChartResult,
  changeChartForm,
  chartConfigOf,
  chartDescription,
  chartFormOf,
  chartPeriodError,
  dataUnavailable,
  emptyChartForm,
  groupingUnavailable,
  isEmptyChart,
  isoDate,
  monthOf,
  type Result,
  typeUnavailable,
  validateChartForm,
} from '@bruzfin/core';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { type ReactNode, useEffect, useState } from 'react';
import { ActivityIndicator, ScrollView, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { ChartView } from '../components/charts';
import {
  Choice,
  DangerTextButton,
  DeleteConfirm,
  Field,
  FormError,
  FormHeader,
  formStyles,
  Input,
  PrimaryButton,
  SecondaryButton,
} from '../components/form';
import { MonthSwitcher } from '../components/MonthSwitcher';

type Loaded =
  | { readonly status: 'loading' }
  | { readonly status: 'error'; readonly message: string }
  | { readonly status: 'ready'; readonly chart: Chart | null };

/** Novo gráfico (`/grafico`) ou edição (`/grafico?id=...`), seguindo App-GraficoForm. */
export function ChartFormScreen() {
  const router = useRouter();
  const { theme } = useUnistyles();
  const { charts } = useDependencies();
  const { id } = useLocalSearchParams<{ id?: string }>();
  const [loaded, setLoaded] = useState<Loaded>(
    id ? { status: 'loading' } : { status: 'ready', chart: null },
  );
  const [attempt, setAttempt] = useState(0);

  // biome-ignore lint/correctness/useExhaustiveDependencies: attempt é o gatilho do "Tentar de novo"
  useEffect(() => {
    if (!id) return;
    let active = true;
    setLoaded({ status: 'loading' });
    void charts.list().then((result) => {
      if (!active) return;
      if (!result.ok) setLoaded({ status: 'error', message: result.error.message });
      else setLoaded({ status: 'ready', chart: result.value.find((c) => c.id === id) ?? null });
    });
    return () => {
      active = false;
    };
  }, [charts, id, attempt]);

  let body: ReactNode;
  if (loaded.status === 'loading') {
    body = (
      <View style={formStyles.centered}>
        <ActivityIndicator color={theme.colors.brand600} accessibilityLabel="Carregando" />
      </View>
    );
  } else if (loaded.status === 'error') {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="alert" style={formStyles.body}>
          {loaded.message}
        </Text>
        <SecondaryButton
          testID="chart-form-retry"
          label="Tentar de novo"
          onPress={() => setAttempt((n) => n + 1)}
        />
      </View>
    );
  } else if (id && !loaded.chart) {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="alert" style={formStyles.body}>
          Este gráfico não existe mais.
        </Text>
      </View>
    );
  } else {
    body = (
      <ChartForm
        key={loaded.chart?.id ?? 'new'}
        editing={loaded.chart}
        onDone={() => router.back()}
      />
    );
  }

  return (
    <View style={formStyles.container}>
      <FormHeader
        title={id ? 'Editar gráfico' : 'Novo gráfico'}
        backLabel="Voltar para Gráficos"
        backTestID="chart-form-back"
        onBack={() => router.back()}
      />
      {body}
    </View>
  );
}

type Preview =
  | { readonly status: 'loading' }
  | { readonly status: 'invalid' }
  | { readonly status: 'done'; readonly result: Result<ChartResult, ChartError> };

function ChartForm({
  editing,
  onDone,
}: {
  readonly editing: Chart | null;
  readonly onDone: () => void;
}) {
  const { charts } = useDependencies();
  const current = monthOf(isoDate(new Date()));
  const [form, setForm] = useState<ChartFormInput>(() =>
    editing ? chartFormOf(editing, current) : emptyChartForm(current),
  );
  const [errors, setErrors] = useState<ChartFormErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [preview, setPreview] = useState<Preview>({ status: 'loading' });

  const config = chartConfigOf(form);
  const configKey = config ? JSON.stringify(config) : null;

  // Prévia com os dados reais: espera o usuário parar de mexer um instante antes de pedir.
  // biome-ignore lint/correctness/useExhaustiveDependencies: configKey resume a configuração
  useEffect(() => {
    if (!config) {
      setPreview({ status: 'invalid' });
      return;
    }
    let active = true;
    setPreview({ status: 'loading' });
    const timer = setTimeout(() => {
      void charts.data(config, 'HOUSEHOLD').then((result) => {
        if (active) setPreview({ status: 'done', result });
      });
    }, 250);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [charts, configKey]);

  const update = (patch: Partial<ChartFormInput>) => {
    setForm((currentForm) => changeChartForm(currentForm, patch));
    setError(null);
    // O erro do período é recalculado na hora; o do nome some quando ele muda.
    if ('name' in patch) setErrors({});
  };

  const save = async () => {
    if (busy) return;
    const valid = validateChartForm(form);
    if (!valid.ok) {
      setErrors(valid.errors);
      return;
    }
    setBusy(true);
    setError(null);
    const result = editing
      ? await charts.update(editing.id, valid.value.name, valid.value.config)
      : await charts.create(valid.value.name, valid.value.config);
    setBusy(false);
    if (result.ok) onDone();
    else setError(result.error.message);
  };

  const remove = async () => {
    if (!editing || busy) return;
    setBusy(true);
    setError(null);
    const result = await charts.remove(editing.id);
    setBusy(false);
    if (result.ok) {
      onDone();
      return;
    }
    setConfirmingDelete(false);
    setError(result.error.message);
  };

  const reasons = (list: readonly (string | null)[]): string | null =>
    [...new Set(list.filter((r): r is string => r !== null))].join(' ') || null;
  const typeHint = reasons(CHART_TYPES.map((t) => typeUnavailable(t, form)));
  const dataHint = reasons(CHART_DATA_OPTIONS.map((d) => dataUnavailable(d, form)));
  const groupHint = reasons(CHART_GROUPINGS.map((g) => groupingUnavailable(g, form)));
  const previewName = form.name.trim() || 'Prévia';
  const periodError = chartPeriodError(form);

  return (
    <ScrollView contentContainerStyle={formStyles.content} keyboardShouldPersistTaps="handled">
      <View style={styles.preview} testID="chart-preview">
        <Text style={styles.previewTitle}>Prévia</Text>
        {preview.status === 'loading' ? (
          <ActivityIndicator accessibilityLabel="Carregando a prévia" />
        ) : preview.status === 'invalid' ? (
          <Text style={styles.previewEmpty}>Ajuste o período para ver a prévia.</Text>
        ) : !preview.result.ok ? (
          <Text style={styles.previewEmpty}>{preview.result.error.message}</Text>
        ) : isEmptyChart(preview.result.value) || !config ? (
          <Text style={styles.previewEmpty}>Sem lançamentos neste período</Text>
        ) : (
          <View
            testID="chart-preview-body"
            accessible
            accessibilityRole="image"
            accessibilityLabel={chartDescription(
              previewName,
              config,
              current,
              preview.result.value,
            )}
          >
            <ChartView type={form.type} result={preview.result.value} />
          </View>
        )}
      </View>

      <Field label="Nome" error={errors.name}>
        <Input
          testID="chart-name"
          accessibilityLabel="Nome"
          value={form.name}
          maxLength={CHART_NAME_MAX_LENGTH}
          placeholder="Ex.: Gastos com lazer"
          onChangeText={(name) => update({ name })}
          invalid={errors.name !== undefined}
        />
      </Field>

      <Options label="Tipo" hint={typeHint}>
        {CHART_TYPES.map((type) => (
          <Choice
            key={type}
            testID={`chart-type-${type}`}
            label={CHART_TYPE_LABELS[type]}
            selected={form.type === type}
            disabled={typeUnavailable(type, form) !== null}
            onPress={() => update({ type })}
            segment
          />
        ))}
      </Options>

      <Options label="Dados" hint={dataHint} radio>
        {CHART_DATA_OPTIONS.map((data) => (
          <Choice
            key={data}
            testID={`chart-data-${data}`}
            label={CHART_DATA_LABELS[data]}
            selected={form.data === data}
            disabled={dataUnavailable(data, form) !== null}
            onPress={() => update({ data })}
            radio
          />
        ))}
      </Options>

      <Options label="Agrupar por" hint={groupHint} radio>
        {CHART_GROUPINGS.map((groupBy) => (
          <Choice
            key={groupBy}
            testID={`chart-group-${groupBy}`}
            label={CHART_GROUPING_LABELS[groupBy]}
            selected={form.groupBy === groupBy}
            disabled={groupingUnavailable(groupBy, form) !== null}
            onPress={() => update({ groupBy })}
            radio
          />
        ))}
      </Options>

      <Options label="Período" hint={null} radio>
        {CHART_PERIODS.map((period) => (
          <Choice
            key={period}
            testID={`chart-period-${period}`}
            label={CHART_PERIOD_LABELS[period]}
            selected={form.period === period}
            onPress={() => update({ period })}
            radio
          />
        ))}
      </Options>

      {form.period === 'CUSTOM' ? (
        <View style={formStyles.field}>
          <Text style={formStyles.label}>De</Text>
          <MonthSwitcher
            month={form.from}
            current={current}
            onChange={(from) => update({ from })}
            testIDPrefix="chart-from"
          />
          <Text style={formStyles.label}>Até</Text>
          <MonthSwitcher
            month={form.to}
            current={current}
            onChange={(to) => update({ to })}
            testIDPrefix="chart-to"
          />
          {periodError ? (
            <Text style={styles.periodError} accessibilityRole="alert">
              {periodError}
            </Text>
          ) : null}
        </View>
      ) : null}

      <FormError message={error} />

      {confirmingDelete && editing ? (
        <DeleteConfirm
          testIDPrefix="chart-delete"
          title={`Excluir o gráfico “${editing.name}”?`}
          busy={busy}
          confirmLabel="Excluir gráfico"
          onCancel={() => setConfirmingDelete(false)}
          onConfirm={() => void remove()}
        >
          <Text style={formStyles.hint}>
            Só o gráfico é apagado. Seus lançamentos continuam como estão.
          </Text>
        </DeleteConfirm>
      ) : (
        <>
          <PrimaryButton
            testID="chart-save"
            label={editing ? 'Salvar alterações' : 'Criar gráfico'}
            busy={busy}
            onPress={() => void save()}
          />
          {editing ? (
            <DangerTextButton
              testID="chart-delete"
              label="Excluir gráfico"
              onPress={() => {
                setConfirmingDelete(true);
                setError(null);
              }}
            />
          ) : null}
        </>
      )}
    </ScrollView>
  );
}

function Options({
  label,
  hint,
  radio = false,
  children,
}: {
  readonly label: string;
  readonly hint: string | null;
  readonly radio?: boolean;
  readonly children: ReactNode;
}) {
  return (
    <View style={formStyles.field} accessibilityRole="radiogroup" accessibilityLabel={label}>
      <Text style={formStyles.label}>{label}</Text>
      <View style={radio ? formStyles.options : styles.row}>{children}</View>
      {hint ? <Text style={formStyles.hint}>{hint}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  preview: {
    borderRadius: theme.radius.lg,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
    padding: theme.spacing[4],
    gap: theme.spacing[4],
    minHeight: 140,
  },
  previewTitle: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  previewEmpty: {
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.inkMuted,
    textAlign: 'center',
    paddingVertical: theme.spacing[4],
  },
  row: {
    flexDirection: 'row',
    gap: theme.spacing[2],
  },
  periodError: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.negative,
  },
}));
