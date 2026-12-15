import {
  axisLabel,
  type ChartResult,
  type ChartSeries,
  type ChartType,
  chartScale,
  donutSlices,
  seriesMarker,
  shortMonthLabel,
} from '@bruzfin/core';
import { useState } from 'react';
import { type LayoutChangeEvent, Text, View } from 'react-native';
import Svg, { Circle, G, Line, Path, Rect, Text as SvgText } from 'react-native-svg';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';

type Colors = ReturnType<typeof useUnistyles>['theme']['colors'];

/**
 * Cor de cada série. Entradas e saídas têm cor fixa (com seta e sinal na legenda: nunca só cor);
 * grupos seguem a ordem do design (brand, gold, ink, ink-muted) e "Outros" fica neutro.
 */
export const seriesColor = (series: ChartSeries, index: number, colors: Colors): string => {
  if (series.kind === 'INCOME') return colors.positive;
  if (series.kind === 'EXPENSE') return colors.negative;
  if (series.kind === 'BALANCE') return colors.brand600;
  if (series.key === 'others') return colors.border;
  const palette = [colors.brand600, colors.gold500, colors.ink, colors.inkMuted, colors.brand100];
  return palette[index % palette.length] ?? colors.brand600;
};

const PLOT_HEIGHT = 160;
const AXIS_WIDTH = 52;
const MONTH_ROW = 18;

/** Mede a largura disponível: o SVG é desenhado em pixels. */
function useWidth() {
  const [width, setWidth] = useState(0);
  const onLayout = (event: LayoutChangeEvent) => {
    const next = Math.floor(event.nativeEvent.layout.width);
    if (next !== width) setWidth(next);
  };
  return { width, onLayout };
}

type ChartViewProps = {
  readonly type: ChartType;
  readonly result: ChartResult;
};

/** Desenha o gráfico do tipo pedido. O texto para o leitor de tela fica no cartão, não aqui. */
export function ChartView({ type, result }: ChartViewProps) {
  if (type === 'DONUT') return <DonutChart result={result} />;
  return <CartesianChart result={result} line={type === 'LINE'} />;
}

function DonutChart({ result }: { readonly result: ChartResult }) {
  const { theme } = useUnistyles();
  const { total, slices } = donutSlices(result);
  const size = 148;
  const stroke = 22;
  const radius = (size - stroke) / 2;
  const circumference = 2 * Math.PI * radius;
  let offset = 0;

  return (
    <View style={styles.donutRow}>
      <View style={{ width: size, height: size }}>
        <Svg
          width={size}
          height={size}
          accessibilityElementsHidden
          importantForAccessibility="no-hide-descendants"
        >
          <G rotation={-90} origin={`${size / 2}, ${size / 2}`}>
            {slices.map((slice, index) => {
              const length = slice.share * circumference;
              const dash = (
                <Circle
                  key={slice.series.key}
                  cx={size / 2}
                  cy={size / 2}
                  r={radius}
                  fill="none"
                  stroke={seriesColor(slice.series, index, theme.colors)}
                  strokeWidth={stroke}
                  strokeDasharray={`${length} ${circumference - length}`}
                  strokeDashoffset={-offset}
                />
              );
              offset += length;
              return dash;
            })}
          </G>
        </Svg>
        <View style={styles.donutCenter} pointerEvents="none">
          <Text style={styles.donutCaption}>Total</Text>
          <Text style={styles.donutTotal} numberOfLines={1} adjustsFontSizeToFit>
            {total?.format() ?? ''}
          </Text>
        </View>
      </View>
      <View style={styles.legend}>
        {slices.map((slice, index) => (
          <View key={slice.series.key} style={styles.legendRow}>
            <View
              style={[
                styles.dot,
                { backgroundColor: seriesColor(slice.series, index, theme.colors) },
              ]}
            />
            <Text style={styles.legendLabel} numberOfLines={1}>
              {slice.series.label}
            </Text>
            <Text style={styles.legendValue}>{slice.percent}%</Text>
          </View>
        ))}
      </View>
    </View>
  );
}

/** Barras (entradas x saídas lado a lado; grupos empilhados) ou linha, com os meses no eixo. */
function CartesianChart({
  result,
  line,
}: {
  readonly result: ChartResult;
  readonly line: boolean;
}) {
  const { theme } = useUnistyles();
  const { width, onLayout } = useWidth();
  const stacked = !line && result.series.some((s) => s.kind === 'GROUP');
  const scale = chartScale(result, stacked);
  const plotWidth = Math.max(width - AXIS_WIDTH, 0);
  const slot = result.months.length === 0 ? 0 : plotWidth / result.months.length;
  const y = (cents: number) =>
    PLOT_HEIGHT - ((cents - scale.min) / (scale.max - scale.min || 1)) * PLOT_HEIGHT;
  const zero = y(0);
  // Doze meses não cabem todos: mostra um sim, um não.
  const every = slot < 26 ? 2 : 1;

  return (
    <View style={styles.cartesian}>
      <View onLayout={onLayout} style={{ height: PLOT_HEIGHT + MONTH_ROW }}>
        {width > 0 ? (
          <Svg
            width={width}
            height={PLOT_HEIGHT + MONTH_ROW}
            accessibilityElementsHidden
            importantForAccessibility="no-hide-descendants"
          >
            {scale.ticks.map((tick) => (
              <G key={tick}>
                <Line
                  x1={AXIS_WIDTH}
                  x2={width}
                  y1={y(tick)}
                  y2={y(tick)}
                  stroke={theme.colors.border}
                  strokeWidth={tick === 0 ? 1.5 : 1}
                />
                <SvgText
                  x={AXIS_WIDTH - 6}
                  y={y(tick) + 4}
                  fontSize={10}
                  textAnchor="end"
                  fill={theme.colors.inkMuted}
                >
                  {axisLabel(tick)}
                </SvgText>
              </G>
            ))}
            {result.months.map((month, i) =>
              i % every === 0 || i === result.months.length - 1 ? (
                <SvgText
                  key={month}
                  x={AXIS_WIDTH + slot * i + slot / 2}
                  y={PLOT_HEIGHT + MONTH_ROW - 4}
                  fontSize={10}
                  textAnchor="middle"
                  fill={theme.colors.inkMuted}
                >
                  {shortMonthLabel(month)}
                </SvgText>
              ) : null,
            )}
            {line
              ? result.series.map((series, s) => {
                  const color = seriesColor(series, s, theme.colors);
                  const points = series.values.map((v, i) => ({
                    x: AXIS_WIDTH + slot * i + slot / 2,
                    y: y(v.cents),
                  }));
                  const d = points.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x} ${p.y}`).join(' ');
                  return (
                    <G key={series.key}>
                      <Path
                        d={d}
                        stroke={color}
                        strokeWidth={2}
                        fill="none"
                        strokeLinejoin="round"
                      />
                      {points.map((p, i) => (
                        <Circle key={result.months[i]} cx={p.x} cy={p.y} r={3} fill={color} />
                      ))}
                    </G>
                  );
                })
              : result.months.map((month, i) => {
                  const left = AXIS_WIDTH + slot * i;
                  if (stacked) {
                    const barWidth = Math.min(slot * 0.5, 28);
                    let up = 0;
                    let down = 0;
                    return (
                      <G key={month}>
                        {result.series.map((series, s) => {
                          const cents = series.values[i]?.cents ?? 0;
                          const from = cents >= 0 ? up : down;
                          const to = from + cents;
                          if (cents >= 0) up = to;
                          else down = to;
                          return (
                            <Rect
                              key={series.key}
                              x={left + (slot - barWidth) / 2}
                              y={Math.min(y(from), y(to))}
                              width={barWidth}
                              height={Math.abs(y(from) - y(to))}
                              fill={seriesColor(series, s, theme.colors)}
                            />
                          );
                        })}
                      </G>
                    );
                  }
                  const group = Math.min(slot * 0.7, 40 * result.series.length);
                  const barWidth = group / Math.max(result.series.length, 1);
                  return (
                    <G key={month}>
                      {result.series.map((series, s) => {
                        const top = y(series.values[i]?.cents ?? 0);
                        return (
                          <Rect
                            key={series.key}
                            x={left + (slot - group) / 2 + s * barWidth + 1}
                            y={Math.min(top, zero)}
                            width={Math.max(barWidth - 2, 1)}
                            height={Math.abs(zero - top)}
                            rx={2}
                            fill={seriesColor(series, s, theme.colors)}
                          />
                        );
                      })}
                    </G>
                  );
                })}
          </Svg>
        ) : null}
      </View>
      <View style={styles.legendWrap}>
        {result.series.map((series, s) => {
          const marker = seriesMarker(series.kind);
          return (
            <View key={series.key} style={styles.legendChip}>
              <View
                style={[styles.dot, { backgroundColor: seriesColor(series, s, theme.colors) }]}
              />
              <Text style={styles.legendLabel} numberOfLines={1}>
                {marker ? `${marker} ` : ''}
                {series.label}
              </Text>
              <Text style={styles.legendValue}>
                {series.kind === 'INCOME'
                  ? `+ ${series.total.format()}`
                  : series.kind === 'EXPENSE'
                    ? `− ${series.total.format()}`
                    : series.total.format({ sign: 'negative' })}
              </Text>
            </View>
          );
        })}
      </View>
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  donutRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[4],
  },
  donutCenter: {
    position: 'absolute',
    top: 0,
    bottom: 0,
    left: 30,
    right: 30,
    alignItems: 'center',
    justifyContent: 'center',
  },
  donutCaption: {
    fontFamily: theme.font('sans', 500),
    fontSize: 12,
    lineHeight: 16,
    color: theme.colors.inkMuted,
  },
  donutTotal: {
    fontFamily: theme.font('display', 700),
    fontSize: 15,
    lineHeight: 20,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  legend: {
    flex: 1,
    gap: theme.spacing[2],
  },
  legendRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
  },
  legendWrap: {
    gap: theme.spacing[1],
  },
  legendChip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
  },
  dot: {
    width: 10,
    height: 10,
    borderRadius: 5,
  },
  legendLabel: {
    flex: 1,
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  legendValue: {
    fontFamily: theme.font('display', 700),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  cartesian: {
    gap: theme.spacing[2],
  },
}));
