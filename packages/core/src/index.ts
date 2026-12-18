export {
  type AccountFormError,
  type AccountSaveError,
  AccountService,
} from './application/accounts/account-service';
export type {
  AccountError,
  AccountErrorCode,
  AccountGateway,
} from './application/accounts/ports';
export {
  AppLock,
  type AppLockSettings,
  type AppLockState,
  type DeviceAuthenticator,
  type UnlockOutcome,
} from './application/auth/app-lock';
export { InMemorySessionStore } from './application/auth/in-memory-session-store';
export type {
  AuthGateway,
  AuthorizationError,
  AuthorizationErrorCode,
  AuthorizationMode,
  Clock,
  CurrentUserError,
  CurrentUserErrorCode,
  CurrentUserGateway,
  PendingRevocationQueue,
  SessionEndReason,
  SessionStore,
  TokenGateway,
  TokenRefreshError,
  TokenRefreshErrorCode,
  TokenStorage,
} from './application/auth/ports';
export { systemClock } from './application/auth/ports';
export { SessionManager, type SessionManagerOptions } from './application/auth/session-manager';
export {
  type SessionStarter,
  SignIn,
  type SignInError,
  type SignInErrorCode,
  type SignInInput,
} from './application/auth/sign-in';
export {
  type CatalogFormError,
  CatalogService,
  type CategorySaveError,
  type MerchantSaveError,
  type TagSaveError,
} from './application/catalog/catalog-service';
export type {
  CatalogError,
  CatalogErrorCode,
  CatalogGateway,
} from './application/catalog/ports';
export { HouseholdService } from './application/household/household-service';
export type {
  HouseholdError,
  HouseholdErrorCode,
  HouseholdGateway,
  SessionUserUpdater,
} from './application/household/ports';
export type {
  ImportError,
  ImportErrorCode,
  ImportGateway,
  ReviewChanges,
} from './application/imports/ports';
export type {
  ChartError,
  ChartErrorCode,
  ChartGateway,
  SummaryError,
  SummaryErrorCode,
  SummaryGateway,
} from './application/insights/ports';
export {
  ConnectionMonitor,
  type ConnectionState,
  offlineLabel,
} from './application/offline/connection-monitor';
export type {
  TransactionError,
  TransactionErrorCode,
  TransactionGateway,
  TransactionQuery,
} from './application/transactions/ports';
export {
  type TransactionFormError,
  type TransactionSaveError,
  TransactionService,
} from './application/transactions/transaction-service';
export type { UseCase } from './application/use-case';
export {
  ACCOUNT_NAME_MAX_LENGTH,
  ACCOUNT_TYPE_LABELS,
  ACCOUNT_TYPES,
  type Account,
  type AccountType,
  type AccountVisibility,
  type CardTerms,
  isCardType,
  paymentAccountOptions,
  VISIBILITY_LABELS,
} from './domain/accounts/account';
export {
  type AccountDraft,
  type AccountFormErrors,
  type AccountFormField,
  type AccountFormInput,
  accountFormOf,
  emptyAccountForm,
  validateAccountForm,
} from './domain/accounts/account-form';
export {
  type CalendarDate,
  calendarDateOf,
  formatDayMonth,
  nextClosingDate,
} from './domain/accounts/card-cycle';
export type {
  AuthTokens,
  CurrentUser,
  CurrentUserHousehold,
  Session,
} from './domain/auth/session';
export {
  CATEGORY_ICON_LABELS,
  CATEGORY_ICONS,
  CATEGORY_KIND_LABELS,
  CATEGORY_KINDS,
  CATEGORY_NAME_MAX_LENGTH,
  type Category,
  type CategoryIcon,
  type CategoryKind,
  MERCHANT_MAX_TAGS,
  MERCHANT_NAME_MAX_LENGTH,
  type Merchant,
  merchantCountLabel,
  normalizeTagName,
  replacementOptions,
  TAG_NAME_MAX_LENGTH,
  type Tag,
  tagUsageLabel,
} from './domain/catalog/catalog';
export {
  type CategoryDraft,
  type CategoryFormErrors,
  type CategoryFormInput,
  categoryFormOf,
  emptyCategoryForm,
  emptyMerchantForm,
  type MerchantDraft,
  type MerchantFormErrors,
  type MerchantFormInput,
  merchantFormOf,
  validateCategoryForm,
  validateMerchantForm,
  validateTagName,
} from './domain/catalog/catalog-form';
export {
  HOUSEHOLD_NAME_MAX_LENGTH,
  type Household,
  type HouseholdInvite,
  type HouseholdMember,
  type HouseholdRole,
  normalizeInviteCode,
  validateHouseholdName,
} from './domain/household/household';
export {
  COLUMN_ROLE_LABELS,
  type ColumnMapping,
  type ColumnRole,
  columnOption,
  defaultDescription,
  IMPORT_MAX_BYTES,
  type ImportFile,
  type ImportPreview,
  type ImportResult,
  importSummary,
  mappingError,
  needsMapping,
  pendingLabel,
  REVIEW_DESCRIPTION_MAX,
  REVIEW_ORIGIN_LABELS,
  type ReviewItem,
  type ReviewOrigin,
  readyToAdd,
  reviewDescription,
  type StatementFormat,
  type SuggestionSource,
  suggestionText,
} from './domain/imports/review';
export {
  axisLabel,
  CHART_DATA_LABELS,
  CHART_GROUPING_LABELS,
  CHART_PERIOD_LABELS,
  CHART_TYPE_LABELS,
  type Chart,
  type ChartConfig,
  type ChartData,
  type ChartGrouping,
  type ChartPeriod,
  type ChartResult,
  type ChartScale,
  type ChartSeries,
  type ChartSeriesKind,
  type ChartType,
  chartDescription,
  chartMonths,
  chartScale,
  chartSubtitle,
  type DonutSlice,
  donutSlices,
  isEmptyChart,
  periodLabel,
  seriesMarker,
  shortMonthLabel,
} from './domain/insights/chart';
export {
  CHART_DATA_OPTIONS,
  CHART_GROUPINGS,
  CHART_MAX_MONTHS,
  CHART_NAME_MAX_LENGTH,
  CHART_PERIODS,
  CHART_TYPES,
  type ChartFormErrors,
  type ChartFormInput,
  changeChartForm,
  chartConfigOf,
  chartFormOf,
  chartPeriodError,
  dataUnavailable,
  emptyChartForm,
  groupingUnavailable,
  typeUnavailable,
  type ValidChartForm,
  validateChartForm,
} from './domain/insights/chart-form';
export {
  type CategorySpending,
  groupByDay,
  inScope,
  limitAlerts,
  limitAlertText,
  listTotals,
  type MonthSummary,
  SUMMARY_SCOPE_LABELS,
  type SummaryScope,
  spendingShare,
  type TransactionDay,
} from './domain/insights/summary';
export {
  type Currency,
  type FormatOptions,
  Money,
  type MoneyError,
  type MoneyErrorCode,
  type SignDisplay,
} from './domain/money/money';
export {
  addDays,
  addMonths,
  dayLabel,
  formatBrDate,
  isoDate,
  isValidIsoDate,
  monthLabel,
  monthOf,
  parseBrDate,
  type YearMonth,
} from './domain/transactions/dates';
export {
  categoriesFor,
  categoryFitsDirection,
  DIRECTION_LABELS,
  type Direction,
  signedAmount,
  suggestMerchants,
  TRANSACTION_DESCRIPTION_MAX_LENGTH,
  TRANSACTION_MAX_TAGS,
  type Transaction,
} from './domain/transactions/transaction';
export {
  addTag,
  applyMerchant,
  changeDirection,
  emptyTransactionForm,
  type TransactionDraft,
  type TransactionFormErrors,
  type TransactionFormInput,
  transactionFormOf,
  validateTransactionForm,
} from './domain/transactions/transaction-form';
export { type DomainError, domainError } from './shared/domain-error';
export {
  type Err,
  err,
  flatMap,
  isErr,
  isOk,
  map,
  type Ok,
  ok,
  type Result,
  unwrapOr,
} from './shared/result';
