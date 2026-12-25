import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { PageHeader } from '../components/PageHeader';
import { StatusPill } from '../components/StatusPill';
import { EmptyState, ErrorBanner, TableSkeleton } from '../components/States';
import {
  AlertCircleIcon,
  AlertTriangleIcon,
  ArrowRightIcon,
  CheckCircleIcon,
  QualityIcon,
  RefreshIcon,
} from '../components/Icons';
import { api } from '../lib/api';
import {
  formatDateTime,
  formatDuration,
  formatInteger,
  formatPercent,
  formatRunId,
  humanizeCheckName,
} from '../lib/format';
import { useApiResource } from '../lib/useApiResource';
import type { QualityCheck, QualityStatus } from '../lib/types';

type CheckFilter = QualityStatus | 'ALL';

const FILTERS: Array<{ value: CheckFilter; label: string }> = [
  { value: 'ALL', label: 'All checks' },
  { value: 'FAIL', label: 'Failed' },
  { value: 'WARN', label: 'Warnings' },
  { value: 'PASS', label: 'Passed' },
];

const SEVERITY: Record<QualityStatus, number> = { FAIL: 0, WARN: 1, PASS: 2 };

function dimensionLabel(dimension: string): string {
  return dimension
    .split(' ')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ');
}

function CheckDetailLink({ check }: { check: QualityCheck }) {
  if (check.checkName === 'companies_municipality_coverage' && check.affectedCount > 0) {
    return (
      <Link to="/territories?dq=WARN" className="link-inline check-link">
        View affected municipalities <ArrowRightIcon size={12} />
      </Link>
    );
  }
  return null;
}

export function DataQualityPage() {
  const navigate = useNavigate();
  const quality = useApiResource(() => api.quality(), []);
  const [filter, setFilter] = useState<CheckFilter>('ALL');

  const data = quality.data;
  const checks = data?.checks ?? [];
  const summary = data?.summary ?? { total: 0, pass: 0, warn: 0, fail: 0, passRate: 0 };

  const sortedChecks = useMemo(
    () => [...checks].sort((a, b) => SEVERITY[a.status] - SEVERITY[b.status] || a.id - b.id),
    [checks],
  );
  const filteredChecks = useMemo(
    () => sortedChecks.filter((check) => filter === 'ALL' || check.status === filter),
    [sortedChecks, filter],
  );

  const counts = useMemo(() => {
    const base: Record<CheckFilter, number> = { ALL: checks.length, PASS: 0, WARN: 0, FAIL: 0 };
    for (const check of checks) {
      base[check.status] += 1;
    }
    return base;
  }, [checks]);

  return (
    <div className="page">
      <PageHeader
        eyebrow="GOVERNANCE / DATA QUALITY"
        title="Data quality"
        description="Quality checks run after every mart build: completeness, validity, uniqueness, range, referential integrity and consistency across the curated INE and MITECO snapshots."
        actions={
          <button type="button" className="btn btn-secondary" onClick={quality.reload} disabled={quality.loading}>
            <RefreshIcon size={16} />
            Refresh
          </button>
        }
      />

      {quality.error && !data ? <ErrorBanner message={quality.error} onRetry={quality.reload} /> : null}
      {quality.error && data ? <ErrorBanner title="Showing last loaded checks" message={quality.error} onRetry={quality.reload} /> : null}

      {!data && quality.loading ? (
        <>
          <div className="dq-summary-grid" aria-busy="true" aria-label="Loading quality summary">
            {Array.from({ length: 4 }, (_, index) => (
              <div className="card dq-summary-card" key={index}>
                <div className="skeleton skeleton-label" />
                <div className="skeleton skeleton-value" />
                <div className="skeleton skeleton-hint" />
              </div>
            ))}
          </div>
          <TableSkeleton rows={8} label="Loading data quality checks" />
        </>
      ) : null}

      {data ? (
        <>
          {checks.length === 0 ? (
            <div className="card">
              {data.run ? (
                <div className="table-state-pad">
                  <ErrorBanner
                    title="Latest build did not produce quality results"
                    message="The buildMartsJob run exists but no checks were recorded. Inspect the run log for the failure cause."
                    onRetry={quality.reload}
                  />
                </div>
              ) : null}
              <EmptyState
                icon={<QualityIcon size={24} />}
                title="No quality checks yet"
                description="Run the pipeline from the overview to build the marts and evaluate the data-quality rules."
                action={
                  <button type="button" className="btn btn-primary" onClick={() => navigate('/')}>
                    Go to overview
                  </button>
                }
              />
            </div>
          ) : (
            <>
              <div className="dq-summary-grid">
                <article className="card dq-summary-card dq-summary-rate">
                  <p className="kpi-label">Quality pass rate</p>
                  <p className="kpi-value">{formatPercent(summary.passRate)}</p>
                  <div className="progress" role="presentation">
                    <span className="progress-fill progress-fill-success" style={{ width: `${Math.max(0, Math.min(100, summary.passRate))}%` }} />
                  </div>
                  <p className="kpi-hint">
                    {summary.pass} of {summary.total} checks passing
                  </p>
                </article>
                <article className="card dq-summary-card dq-summary-pass">
                  <div className="dq-summary-top">
                    <p className="kpi-label">Passed checks</p>
                    <span className="dq-summary-icon dq-icon-pass">
                      <CheckCircleIcon size={18} />
                    </span>
                  </div>
                  <p className="kpi-value mono">{formatInteger(summary.pass)}</p>
                  <p className="kpi-hint">Rules within threshold</p>
                </article>
                <article className="card dq-summary-card dq-summary-warn">
                  <div className="dq-summary-top">
                    <p className="kpi-label">Warnings</p>
                    <span className="dq-summary-icon dq-icon-warn">
                      <AlertTriangleIcon size={18} />
                    </span>
                  </div>
                  <p className="kpi-value mono">{formatInteger(summary.warn)}</p>
                  <p className="kpi-hint">Within tolerance, review recommended</p>
                </article>
                <article className="card dq-summary-card dq-summary-fail">
                  <div className="dq-summary-top">
                    <p className="kpi-label">Failed checks</p>
                    <span className="dq-summary-icon dq-icon-fail">
                      <AlertCircleIcon size={18} />
                    </span>
                  </div>
                  <p className="kpi-value mono">{formatInteger(summary.fail)}</p>
                  <p className="kpi-hint">Outside threshold — investigate</p>
                </article>
              </div>

              <section className="card dq-run-card" aria-label="Latest build run">
                <div className="dq-run-main">
                  {data.run ? (
                    <>
                      <StatusPill status={data.run.status} />
                      <span className="mono dq-run-id">{formatRunId(data.run.id)}</span>
                      <span className="dq-run-text">
                        {data.run.jobName} · {formatDateTime(data.run.startedAt)} · {formatDuration(data.run.durationMs)} ·{' '}
                        {formatInteger(data.run.readCount)} read / {formatInteger(data.run.writeCount)} written
                      </span>
                    </>
                  ) : (
                    <span className="dq-run-text">No build run metadata available.</span>
                  )}
                </div>
                <div className="dq-run-actions">
                  <span className="card-meta">Checks run {formatDateTime(data.checkedAt)}</span>
                  {data.run ? (
                    <Link to={`/pipeline?run=${data.run.id}`} className="link-inline">
                      Inspect build run <ArrowRightIcon size={12} />
                    </Link>
                  ) : null}
                </div>
              </section>

              <section className="card table-card" aria-label="Quality checks">
                <div className="table-toolbar">
                  <div className="filter-pills" role="group" aria-label="Filter quality checks by status">
                    {FILTERS.map((option) => (
                      <button
                        key={option.value}
                        type="button"
                        className={`filter-pill${filter === option.value ? ' active' : ''}${option.value === 'FAIL' ? ' filter-pill-fail' : option.value === 'WARN' ? ' filter-pill-warn' : ''}`}
                        aria-pressed={filter === option.value}
                        onClick={() => setFilter(option.value)}
                      >
                        {option.label}
                        <span className="filter-count mono">{counts[option.value]}</span>
                      </button>
                    ))}
                  </div>
                  <div className="toolbar-right">
                    <span className="result-count" aria-live="polite">
                      {formatInteger(filteredChecks.length)} of {formatInteger(checks.length)} checks
                    </span>
                  </div>
                </div>

                {filteredChecks.length === 0 ? (
                  <EmptyState
                    icon={<QualityIcon size={22} />}
                    title="No checks match this filter"
                    description="Switch to another status filter to see the remaining checks."
                    action={
                      <button type="button" className="btn btn-secondary" onClick={() => setFilter('ALL')}>
                        Show all checks
                      </button>
                    }
                  />
                ) : (
                  <div className="table-scroll">
                    <table className="data-table quality-table">
                      <thead>
                        <tr>
                          <th scope="col">Check</th>
                          <th scope="col">Dimension</th>
                          <th scope="col">Status</th>
                          <th scope="col">Affected / Total</th>
                          <th scope="col">Pass rate</th>
                          <th scope="col">Threshold vs actual</th>
                          <th scope="col">Last checked</th>
                        </tr>
                      </thead>
                      <tbody>
                        {filteredChecks.map((check) => (
                          <tr key={check.id} className={`quality-row quality-row-${check.status.toLowerCase()}`}>
                            <td>
                              <span className="cell-strong">{humanizeCheckName(check.checkName)}</span>
                              <span className="cell-sub mono">{check.checkName}</span>
                              {check.detail ? <span className="check-detail">{check.detail}</span> : null}
                              <CheckDetailLink check={check} />
                            </td>
                            <td>
                              <span className="dimension-chip">{dimensionLabel(check.dimension)}</span>
                            </td>
                            <td>
                              <StatusPill status={check.status} />
                            </td>
                            <td className="num">
                              <span className={`affected-count mono${check.affectedCount > 0 ? ' affected-nonzero' : ''}`}>
                                {formatInteger(check.affectedCount)}
                              </span>
                              <span className="cell-sub mono">of {formatInteger(check.totalCount)}</span>
                            </td>
                            <td>
                              <span className="pass-rate-cell">
                                <span className="progress progress-thin" role="presentation">
                                  <span
                                    className={`progress-fill progress-fill-${check.status === 'PASS' ? 'success' : check.status === 'WARN' ? 'warning' : 'error'}`}
                                    style={{ width: `${Math.max(0, Math.min(100, check.passRate))}%` }}
                                  />
                                </span>
                                <span className="mono">{formatPercent(check.passRate)}</span>
                              </span>
                            </td>
                            <td>
                              <span className="threshold-text">{check.threshold ?? '—'}</span>
                              {check.affectedCount > 0 ? (
                                <span className="cell-sub">{formatInteger(check.affectedCount)} offending row{check.affectedCount === 1 ? '' : 's'}</span>
                              ) : (
                                <span className="cell-sub">No offending rows</span>
                              )}
                            </td>
                            <td>
                              <span className="cell-sub">{formatDateTime(check.checkedAt)}</span>
                              <span className="cell-sub mono">{check.runId ? formatRunId(check.runId) : '—'}</span>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
                <div className="table-footer table-footer-plain">
                  <p className="pagination-summary">
                    Rules cover source presence, code format, uniqueness, ranges, referential integrity and year alignment.
                  </p>
                  <p className="pagination-summary">Demo dataset · INE CC BY 4.0 · MITECO reuse policy</p>
                </div>
              </section>
            </>
          )}
        </>
      ) : null}
    </div>
  );
}
