import { describe, expect, it } from 'vitest';
import {
  errorToMessage,
  formatCompact,
  formatDate,
  formatDateTime,
  formatDecimal,
  formatDuration,
  formatInteger,
  formatPercent,
  formatPrice,
  formatRunId,
  formatScore,
  formatTimeAgo,
  humanizeCheckName,
  jobLabel,
  provinceName,
  scoreTone,
  statusLabel,
  statusTone,
  triggerLabel,
} from './format';

describe('formatters', () => {
  it('formats integers and compact numbers', () => {
    expect(formatInteger(8132)).toBe('8,132');
    expect(formatInteger(11553)).toBe('11,553');
    expect(formatInteger(null)).toBe('—');
    expect(formatCompact(49571175)).toBe('49.6M');
    expect(formatCompact(3308949)).toBe('3.3M');
    expect(formatCompact(11553)).toBe('11.6k');
    expect(formatCompact(759)).toBe('759');
  });

  it('formats EUR per litre with 3 Spanish decimals and thousands separators', () => {
    expect(formatPrice(1.603)).toBe('1,603 €/L');
    expect(formatPrice(1.5)).toBe('1,500 €/L');
    expect(formatPrice(1.2345)).toBe('1,235 €/L');
    expect(formatPrice(null)).toBe('—');
  });

  it('formats scores, percentages, durations and run ids', () => {
    expect(formatScore(85, 1)).toBe('85.0');
    expect(formatScore(85.333, 2)).toBe('85.33');
    expect(formatScore(null)).toBe('—');
    expect(formatPercent(83.3)).toBe('83.3%');
    expect(formatPercent(75)).toBe('75.0%');
    expect(formatDuration(583)).toBe('583 ms');
    expect(formatDuration(1554)).toBe('1.55 s');
    expect(formatDuration(null)).toBe('—');
    expect(formatRunId(4)).toBe('#RUN-0004');
    expect(formatRunId(12345)).toBe('#RUN-12345');
    expect(formatDecimal(12.345, 2)).toBe('12.35');
  });

  it('formats dates in Europe/Madrid time', () => {
    expect(formatDateTime('2026-12-25T12:59:03Z')).toBe('25 Dec 2026, 13:59');
    expect(formatDateTime('2026-07-01T10:00:00Z')).toBe('01 Jul 2026, 12:00');
    expect(formatDate('2026-12-25T12:59:03Z')).toBe('25 Dec 2026');
    expect(formatDateTime(null)).toBe('—');
    expect(formatDateTime('not-a-date')).toBe('—');
  });

  it('formats relative time', () => {
    const now = new Date('2026-12-25T13:00:00Z').getTime();
    expect(formatTimeAgo('2026-12-25T12:59:40Z', now)).toBe('just now');
    expect(formatTimeAgo('2026-12-25T12:45:00Z', now)).toBe('15 min ago');
    expect(formatTimeAgo('2026-12-25T10:00:00Z', now)).toBe('3 h ago');
    expect(formatTimeAgo('2026-12-23T13:00:00Z', now)).toBe('2 days ago');
    expect(formatTimeAgo(null, now)).toBe('—');
  });

  it('maps statuses, jobs, triggers and tones to readable labels', () => {
    expect(jobLabel('ingestPopulationJob')).toBe('Ingest population');
    expect(jobLabel('customJob')).toBe('customJob');
    expect(statusLabel('SUCCESS')).toBe('Completed');
    expect(statusLabel('WARN')).toBe('Warning');
    expect(statusLabel('FAILED')).toBe('Failed');
    expect(statusLabel('PASS')).toBe('Pass');
    expect(triggerLabel('MANUAL')).toBe('Manual');
    expect(triggerLabel('SCDF')).toBe('SCDF');
    expect(triggerLabel('STARTUP')).toBe('Startup');
    expect(statusTone('SUCCESS')).toBe('success');
    expect(statusTone('WARN')).toBe('warning');
    expect(statusTone('FAILED')).toBe('error');
    expect(statusTone('RUNNING')).toBe('info');
    expect(statusTone('PASS')).toBe('success');
    expect(statusTone('FAIL')).toBe('error');
  });

  it('handles domain helpers', () => {
    expect(provinceName('02 Albacete')).toBe('Albacete');
    expect(provinceName('46 Valencia/València')).toBe('Valencia/València');
    expect(scoreTone(70)).toBe('high');
    expect(scoreTone(40)).toBe('mid');
    expect(scoreTone(39.9)).toBe('low');
    expect(scoreTone(null)).toBe('low');
    expect(humanizeCheckName('unmatched_fuel_stations')).toBe('Unmatched fuel stations');
    expect(errorToMessage(new Error('boom'))).toBe('boom');
    expect(errorToMessage('weird')).toBe('Unexpected error');
  });
});
