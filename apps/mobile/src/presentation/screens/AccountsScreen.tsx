import {
  ACCOUNT_TYPE_LABELS,
  type Account,
  calendarDateOf,
  formatDayMonth,
  nextClosingDate,
} from '@bruzfin/core';
import { useRouter } from 'expo-router';
import { ActivityIndicator, Pressable, ScrollView, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { Icon } from '../components/icons';
import { MonthTransactions } from '../components/MonthTransactions';
import { Screen } from '../components/Screen';
import { useAccounts } from '../hooks/useAccounts';

/** Linha de rodapé do card: próximo fechamento do cartão ou o tipo da conta. */
export const accountFootnote = (account: Account, today: Date): string =>
  account.card
    ? `Fecha em ${formatDayMonth(nextClosingDate(account.card.closingDay, calendarDateOf(today)))}`
    : ACCOUNT_TYPE_LABELS[account.type];

/** Valor principal do card: saldo da conta ou limite do cartão. */
export const accountAmount = (account: Account): string =>
  account.card ? account.card.creditLimit.format() : (account.balance?.format() ?? '');

/** Aba Contas: um card por conta ou cartão, o "+" para cadastrar e, na fase 6, os lançamentos. */
export function AccountsScreen() {
  const { theme } = useUnistyles();
  const { state, reload } = useAccounts();

  return (
    <Screen title="Contas">
      {state.status === 'loading' ? (
        <ActivityIndicator
          color={theme.colors.brand600}
          accessibilityLabel="Carregando as contas"
        />
      ) : null}
      {state.status === 'error' ? (
        <View style={styles.card}>
          <Text accessibilityRole="alert" style={styles.body}>
            {state.error.message}
          </Text>
          <Pressable
            testID="accounts-retry"
            accessibilityRole="button"
            onPress={() => void reload()}
            style={({ pressed }) => [styles.secondaryButton, pressed && styles.dimmed]}
          >
            <Text style={styles.secondaryLabel}>Tentar de novo</Text>
          </Pressable>
        </View>
      ) : null}
      {state.status === 'ready' ? (
        <ScrollView contentContainerStyle={styles.page}>
          <AccountsList accounts={state.accounts} />
        </ScrollView>
      ) : null}
    </Screen>
  );
}

function AccountsList({ accounts }: { readonly accounts: readonly Account[] }) {
  const router = useRouter();
  const { theme } = useUnistyles();
  const today = new Date();

  if (accounts.length === 0) {
    return (
      <View style={styles.card}>
        <Text accessibilityRole="header" style={styles.cardTitle}>
          Nenhuma conta ainda
        </Text>
        <Text style={styles.body}>
          Cadastre a conta corrente, a poupança, o dinheiro e os cartões. Cada um pode ser
          compartilhado com o lar ou só seu.
        </Text>
        <Pressable
          testID="accounts-add-first"
          accessibilityRole="button"
          onPress={() => router.push('/conta')}
          style={({ pressed }) => [styles.primaryButton, pressed && styles.dimmed]}
        >
          <Text style={styles.primaryLabel}>Adicionar conta ou cartão</Text>
        </Pressable>
      </View>
    );
  }

  return (
    <>
      <ScrollView
        horizontal
        showsHorizontalScrollIndicator={false}
        accessibilityLabel="Contas e cartões"
        style={styles.carousel}
        contentContainerStyle={styles.carouselContent}
      >
        {accounts.map((account, index) => {
          const highlighted = index === 0;
          const amount = accountAmount(account);
          const footnote = accountFootnote(account, today);
          const privacy = account.visibility === 'PRIVATE' ? 'Só minha' : null;
          return (
            <Pressable
              key={account.id}
              testID={`account-${account.id}`}
              accessibilityRole="button"
              accessibilityLabel={[
                account.name,
                account.card ? `limite ${amount}` : `saldo ${amount}`,
                footnote,
                privacy,
              ]
                .filter(Boolean)
                .join(', ')}
              accessibilityHint="Toque para editar"
              onPress={() => router.push({ pathname: '/conta', params: { id: account.id } })}
              style={({ pressed }) => [
                styles.accountCard,
                highlighted && styles.accountCardHighlighted,
                pressed && styles.dimmed,
              ]}
            >
              <Text numberOfLines={1} style={[styles.accountName, highlighted && styles.onBrand]}>
                {account.name}
              </Text>
              <View>
                {account.card ? (
                  <Text style={[styles.caption, highlighted && styles.onBrand]}>Limite</Text>
                ) : null}
                <Text
                  numberOfLines={1}
                  adjustsFontSizeToFit
                  style={[styles.amount, highlighted && styles.onBrand]}
                >
                  {amount}
                </Text>
              </View>
              <Text numberOfLines={1} style={[styles.caption, highlighted && styles.onBrand]}>
                {privacy ? `${footnote} · ${privacy}` : footnote}
              </Text>
            </Pressable>
          );
        })}
        <Pressable
          testID="accounts-add"
          accessibilityRole="button"
          accessibilityLabel="Nova conta ou cartão"
          onPress={() => router.push('/conta')}
          style={({ pressed }) => [styles.addCard, pressed && styles.dimmed]}
        >
          <Icon name="plus" color={theme.colors.ink} strokeWidth={2} />
        </Pressable>
      </ScrollView>
      <Pressable
        testID="accounts-import"
        accessibilityRole="button"
        accessibilityLabel="Importar extrato e revisar compras"
        onPress={() => router.push('/importar')}
        style={({ pressed }) => [styles.importRow, pressed && styles.dimmed]}
      >
        <Icon name="upload" color={theme.colors.brand600} />
        <Text style={styles.importLabel}>Importar extrato e revisar compras</Text>
        <Icon name="forward" color={theme.colors.inkMuted} size={18} />
      </Pressable>
      <MonthTransactions accounts={accounts} />
    </>
  );
}

const styles = StyleSheet.create((theme) => ({
  importRow: {
    minHeight: 48,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingHorizontal: theme.spacing[4],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
  },
  importLabel: {
    flex: 1,
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  page: {
    gap: theme.spacing[4],
    paddingBottom: theme.spacing[6],
  },
  carousel: {
    flexGrow: 0,
    marginHorizontal: -theme.spacing[4],
  },
  carouselContent: {
    paddingHorizontal: theme.spacing[4],
    gap: theme.spacing[2],
  },
  accountCard: {
    width: 168,
    minHeight: 112,
    padding: 14,
    gap: 10,
    borderRadius: theme.radius.lg,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
  },
  accountCardHighlighted: {
    backgroundColor: theme.colors.brand600,
    borderColor: theme.colors.brand600,
  },
  accountName: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  amount: {
    fontFamily: theme.font('display', 700),
    fontSize: 22,
    lineHeight: 28,
    fontVariant: ['tabular-nums'],
    color: theme.colors.ink,
  },
  caption: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  onBrand: {
    color: theme.colors.onBrand,
  },
  addCard: {
    width: 56,
    minHeight: 112,
    borderRadius: theme.radius.lg,
    borderWidth: 1.5,
    borderStyle: 'dashed',
    borderColor: theme.colors.inkMuted,
    alignItems: 'center',
    justifyContent: 'center',
  },
  card: {
    backgroundColor: theme.colors.surface000,
    borderColor: theme.colors.border,
    borderWidth: 1,
    borderRadius: theme.radius.lg,
    padding: theme.spacing[4],
    gap: theme.spacing[2],
  },
  cardTitle: {
    ...theme.typography.heading2,
    color: theme.colors.ink,
  },
  body: {
    ...theme.typography.body,
    color: theme.colors.inkMuted,
  },
  primaryButton: {
    minHeight: 48,
    marginTop: theme.spacing[2],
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
    minHeight: 48,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    alignItems: 'center',
    justifyContent: 'center',
  },
  secondaryLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  dimmed: {
    opacity: 0.7,
  },
}));
