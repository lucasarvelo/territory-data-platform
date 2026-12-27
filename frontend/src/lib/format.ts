const integerFormatter = new Intl.NumberFormat('en-GB');
const oneDecimal = new Intl.NumberFormat('en-GB', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
const twoDecimal = new Intl.NumberFormat('en-GB', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const priceFormatter = new Intl.NumberFormat('en-GB', { minimumFractionDigits: 3, maximumFractionDigits: 3 });
const dateTimeFormatter = new Intl.DateTimeFormat('en-GB', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
  timeZone: 'Europe/Madrid',
});
const dateFormatter = new Intl.DateTimeFormat('en-GB', {
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  timeZone: 'Europe/Madrid',
});

export const EMPTY_VALUE = '—';

export function formatInteger(value: number | null | undefined): string {
  if (value == null || Number.isNaN(value)) {
    return EMPTY_VALUE;
  }
  return integerFormatter.format(value);
}

export function formatCompact(value: number | null | undefined): string {
  if (value == null || Number.isNaN(value)) {
    return EMPTY_VALUE;
  }
  if (Math.abs(value) >= 1_000_000) {
    return `${oneDecimal.format(value / 1_000_000)}M`;
  }
  if (Math.abs(value) >= 10_000) {
    return `${oneDecimal.format(value / 1_000)}k`;
  }
  return integerFormatter.format(value);
}

export function formatDecimal(value: number | null | undefined, digits: 1 | 2 = 1): string {
  if (value == null || Number.isNaN(value)) {
    return EMPTY_VALUE;
  }
  return (digits === 2 ? twoDecimal : oneDecimal).format(value);
}

/** EUR per litre with 3 decimals and English decimal separator, e.g. "1.598 €/L". */
export function formatPrice(value: number | null | undefined): string {
  if (value == null || Number.isNaN(value)) {
    return EMPTY_VALUE;
  }
  return `${priceFormatter.format(value)} €/L`;
}

export function formatScore(value: number | null | undefined, digits: 1 | 2 = 1): string {
  return formatDecimal(value, digits);
}

export function formatPercent(value: number | null | undefined, digits: 1 | 2 = 1): string {
  if (value == null || Number.isNaN(value)) {
    return EMPTY_VALUE;
  }
  return `${(digits === 2 ? twoDecimal : oneDecimal).format(value)}%`;
}

export function formatDuration(ms: number | null | undefined): string {
  if (ms == null || Number.isNaN(ms)) {
    return EMPTY_VALUE;
  }
  if (ms < 1000) {
    return `${Math.round(ms)} ms`;
  }
  return `${twoDecimal.format(ms / 1000)} s`;
}

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return EMPTY_VALUE;
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return EMPTY_VALUE;
  }
  return dateTimeFormatter.format(date);
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) {
    return EMPTY_VALUE;
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return EMPTY_VALUE;
  }
  return dateFormatter.format(date);
}

export function formatTimeAgo(iso: string | null | undefined, now: number = Date.now()): string {
  if (!iso) {
    return EMPTY_VALUE;
  }
  const then = new Date(iso).getTime();
  if (Number.isNaN(then)) {
    return EMPTY_VALUE;
  }
  const seconds = Math.max(0, Math.round((now - then) / 1000));
  if (seconds < 60) {
    return 'just now';
  }
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) {
    return `${minutes} min ago`;
  }
  const hours = Math.round(minutes / 60);
  if (hours < 24) {
    return `${hours} h ago`;
  }
  const days = Math.round(hours / 24);
  return days === 1 ? '1 day ago' : `${days} days ago`;
}

export function formatRunId(id: number): string {
  return `#RUN-${String(id).padStart(4, '0')}`;
}

const JOB_LABELS: Record<string, string> = {
  ingestPopulationJob: 'Ingest population',
  ingestCompaniesJob: 'Ingest companies',
  ingestFuelPricesJob: 'Ingest fuel prices',
  buildMartsJob: 'Build marts & DQ',
};

export function jobLabel(jobName: string): string {
  return JOB_LABELS[jobName] ?? jobName;
}

const STATUS_LABELS: Record<string, string> = {
  SUCCESS: 'Completed',
  COMPLETED: 'Completed',
  WARN: 'Warning',
  WARNING: 'Warning',
  FAILED: 'Failed',
  FAIL: 'Fail',
  RUNNING: 'Running',
  QUEUED: 'Queued',
  PASS: 'Pass',
};

export function statusLabel(status: string): string {
  return STATUS_LABELS[status] ?? status;
}

export type StatusTone = 'success' | 'warning' | 'error' | 'info' | 'neutral';

export function statusTone(status: string): StatusTone {
  switch (status) {
    case 'SUCCESS':
    case 'COMPLETED':
    case 'PASS':
      return 'success';
    case 'WARN':
    case 'WARNING':
      return 'warning';
    case 'FAILED':
    case 'FAIL':
      return 'error';
    case 'RUNNING':
    case 'QUEUED':
      return 'info';
    default:
      return 'neutral';
  }
}

export function triggerLabel(trigger: string): string {
  switch (trigger) {
    case 'MANUAL':
      return 'Manual';
    case 'SCDF':
      return 'SCDF';
    case 'STARTUP':
      return 'Startup';
    case 'SCHEDULED':
      return 'Scheduled';
    default:
      return trigger;
  }
}

export function provinceName(province: string): string {
  return province.replace(/^\d{2}\s+/, '');
}

export function scoreTone(score: number | null | undefined): 'high' | 'mid' | 'low' {
  if (score == null) {
    return 'low';
  }
  if (score >= 70) {
    return 'high';
  }
  if (score >= 40) {
    return 'mid';
  }
  return 'low';
}

export function humanizeCheckName(name: string): string {
  return name
    .split('_')
    .map((part, index) => (index === 0 ? part.charAt(0).toUpperCase() + part.slice(1) : part))
    .join(' ');
}

export function errorToMessage(error: unknown): string {
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return 'Unexpected error';
}
