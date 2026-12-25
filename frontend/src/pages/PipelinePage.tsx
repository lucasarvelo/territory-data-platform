import { useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { PageHeader } from '../components/PageHeader';
import { StatusPill } from '../components/StatusPill';
import { Drawer } from '../components/Drawer';
import { Stepper, type StepItem } from '../components/Stepper';
import { LogViewer } from '../components/LogViewer';
import { EmptyState, ErrorBanner, InfoBanner, TableSkeleton } from '../components/States';
import { useToast } from '../components/Toast';
import {
  ChevronRightIcon,
  ClockIcon,
  PipelineIcon,
  PlayIcon,
  RefreshIcon,
  SpinnerIcon,
} from '../components/Icons';
import { api, ApiRequestError } from '../lib/api';
import {
  EMPTY_VALUE,
  errorToMessage,
  formatDateTime,
  formatDuration,
  formatInteger,
  formatRunId,
  jobLabel,
  triggerLabel,
} from '../lib/format';
import { useApiResource, usePolling } from '../lib/useApiResource';
import type { RunDetail, RunSummary, RunStatus } from '../lib/types';

const FLOW_JOBS = [
  {
    jobName: 'ingestPopulationJob',
    title: 'Ingest population',
    description: 'INE 29005 · municipality population (latest year, Sexo=Total).',
  },
  {
    jobName: 'ingestCompaniesJob',
    title: 'Ingest companies',
    description: 'INE 4721 · companies by municipality (latest year, CNAE total).',
  },
  {
    jobName: 'ingestFuelPricesJob',
    title: 'Ingest fuel prices',
    description: 'MITECO stations · diesel/petrol prices, station coordinates, INE code matching.',
  },
  {
    jobName: 'buildMartsJob',
    title: 'Build marts & DQ',
    description: 'Territory + province marts, opportunity scores and 12 data-quality checks.',
  },
];

type StatusFilter = 'ALL' | RunStatus;
type TimeRange = 'all' | '1h' | '24h' | '7d';

const STATUS_FILTERS: Array<{ value: StatusFilter; label: string }> = [
  { value: 'ALL', label: 'All' },
  { value: 'SUCCESS', label: 'Completed' },
  { value: 'WARN', label: 'Warning' },
  { value: 'FAILED', label: 'Failed' },
  { value: 'RUNNING', label: 'Running' },
];

const RANGE_MS: Record<Exclude<TimeRange, 'all'>, number> = {
  '1h': 60 * 60 * 1000,
  '24h': 24 * 60 * 60 * 1000,
  '7d': 7 * 24 * 60 * 60 * 1000,
};

function RunDetailDrawer({ runId, onClose }: { runId: number; onClose: () => void }) {
  const detail = useApiResource(() => api.run(runId), [runId]);
  const data: RunDetail | null = detail.data;
  const run = data?.run;
  const steps: StepItem[] = (data?.steps ?? []).map((step, index) => ({
    key: `${step.stepName}-${index}`,
    name: step.stepName,
    status: step.status,
    meta: `${formatDuration(step.durationMs)} · read ${formatInteger(step.readCount)} · write ${formatInteger(step.writeCount)} · skipped ${formatInteger(step.skippedCount)}`,
  }));

  return (
    <Drawer
      open
      onClose={onClose}
      title={run ? `${jobLabel(run.jobName)}` : `Run ${formatRunId(runId)}`}
      subtitle={
        <>
          <span className="mono">{formatRunId(runId)}</span>
          {run ? (
            <>
              {' '}
              · {formatDateTime(run.startedAt)} · Trigger {triggerLabel(run.trigger)}
            </>
          ) : null}
        </>
      }
      footer={<span className="card-meta">Spring Batch step executions journaled in pipeline_runs and pipeline_run_steps.</span>}
    >
      {detail.error && !data ? <ErrorBanner message={detail.error} onRetry={detail.reload} /> : null}
      {!data && detail.loading ? (
        <div className="drawer-skeleton" aria-busy="true" aria-label="Loading run details">
          <div className="skeleton skeleton-label" />
          <div className="skeleton skeleton-value" />
          <div className="skeleton skeleton-hint" />
          <div className="skeleton skeleton-block" />
          <div className="skeleton skeleton-block" />
        </div>
      ) : null}
      {data && run ? (
        <>
          <div className="run-detail-head">
            <div className="run-detail-status">
              <StatusPill status={run.status} />
              <span className="mono run-detail-id">{formatRunId(run.id)}</span>
              <span className="pill pill-neutral">
                <span className="pill-dot" aria-hidden="true" />
                {triggerLabel(run.trigger)}
              </span>
            </div>
            <dl className="meta-grid">
              <div>
                <dt>Started</dt>
                <dd>{formatDateTime(run.startedAt)}</dd>
              </div>
              <div>
                <dt>Finished</dt>
                <dd>{formatDateTime(run.finishedAt)}</dd>
              </div>
              <div>
                <dt>Duration</dt>
                <dd className="mono">{formatDuration(run.durationMs)}</dd>
              </div>
              <div>
                <dt>Job execution</dt>
                <dd className="mono">{run.jobExecutionId ?? EMPTY_VALUE}</dd>
              </div>
              <div>
                <dt>Read / Write / Skipped</dt>
                <dd className="mono">
                  {formatInteger(run.readCount)} / {formatInteger(run.writeCount)} / {formatInteger(run.skippedCount)}
                </dd>
              </div>
              <div>
                <dt>Job</dt>
                <dd className="mono">{run.jobName}</dd>
              </div>
            </dl>
          </div>

          {run.status === 'FAILED' ? (
            <InfoBanner tone="error" title="Run failed">
              {run.message ?? 'The job did not complete. Inspect the step metrics and log below.'}
            </InfoBanner>
          ) : run.status === 'WARN' ? (
            <InfoBanner tone="warning" title="Run completed with warnings">
              {run.message ?? 'Completed with skipped records or data-quality warnings.'}
            </InfoBanner>
          ) : run.status === 'RUNNING' ? (
            <InfoBanner tone="info" title="Run in progress">
              {run.message ?? 'The job is currently executing.'}
            </InfoBanner>
          ) : (
            <InfoBanner tone="success" title="Run completed">
              {run.message ?? 'All steps completed successfully.'}
            </InfoBanner>
          )}

          <section className="drawer-section" aria-label="Step progress">
            <h3 className="drawer-section-title">Steps</h3>
            {steps.length > 0 ? <Stepper steps={steps} ariaLabel="Run steps" /> : <p className="card-meta">No step executions recorded.</p>}
          </section>

          {data.steps.length > 0 ? (
            <section className="drawer-section" aria-label="Step metrics">
              <h3 className="drawer-section-title">Step metrics</h3>
              <div className="table-scroll">
                <table className="data-table compact-table">
                  <thead>
                    <tr>
                      <th scope="col">Step</th>
                      <th scope="col">Status</th>
                      <th scope="col" className="num">Read</th>
                      <th scope="col" className="num">Write</th>
                      <th scope="col" className="num">Skipped</th>
                      <th scope="col" className="num">Duration</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.steps.map((step, index) => (
                      <tr key={`${step.stepName}-${index}`}>
                        <td>
                          <span className="mono">{step.stepName}</span>
                        </td>
                        <td>
                          <StatusPill status={step.status} pulse={false} />
                        </td>
                        <td className="num mono">{formatInteger(step.readCount)}</td>
                        <td className="num mono">{formatInteger(step.writeCount)}</td>
                        <td className="num mono">{formatInteger(step.skippedCount)}</td>
                        <td className="num mono">{formatDuration(step.durationMs)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          ) : null}

          {data.logLines.length > 0 ? (
            <section className="drawer-section" aria-label="Run log">
              <LogViewer lines={data.logLines} ariaLabel={`Log for run ${formatRunId(run.id)}`} />
            </section>
          ) : null}
        </>
      ) : null}
    </Drawer>
  );
}

export function PipelinePage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const { pushToast } = useToast();
  const runs = useApiResource(() => api.runs(50), []);
  const overview = useApiResource(() => api.overview(), []);

  const initialRunParam = searchParams.get('run');
  const [selectedRunId, setSelectedRunId] = useState<number | null>(() => {
    if (initialRunParam && /^\d+$/.test(initialRunParam)) {
      return Number(initialRunParam);
    }
    return null;
  });
  const [busy, setBusy] = useState(false);
  const [polling, setPolling] = useState(false);
  const [requestError, setRequestError] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('ALL');
  const [timeRange, setTimeRange] = useState<TimeRange>('all');
  const wasRunning = useRef(false);

  const data = runs.data;
  const allRuns = data?.items ?? [];
  const running = overview.data?.refreshInProgress ?? false;
  const active = polling || running;
  const refreshBusy = busy || active;

  // Start polling when the page opens while a refresh is already running.
  useEffect(() => {
    if (running) {
      setPolling(true);
    }
  }, [running]);

  usePolling(
    async () => {
      try {
        const [runsNext, overviewNext] = await Promise.all([api.runs(50), api.overview()]);
        runs.setData(runsNext);
        overview.setData(overviewNext);
        if (!overviewNext.refreshInProgress) {
          setPolling(false);
          const last = overviewNext.lastRefresh;
          if (last) {
            if (last.status === 'FAILED') {
              pushToast({ kind: 'error', title: 'Pipeline refresh failed', message: last.message ?? 'Inspect the failed run for details.' });
            } else if (last.status === 'WARN') {
              pushToast({ kind: 'warning', title: 'Pipeline completed with warnings', message: last.message ?? 'Review data-quality checks.' });
            } else {
              pushToast({ kind: 'success', title: 'Pipeline completed', message: last.message ?? 'Marts are up to date.' });
            }
          }
        }
      } catch {
        // Keep the last loaded data during transient polling failures.
      }
    },
    1200,
    polling,
  );

  // If the refresh finished outside our polling loop, stop showing the busy state.
  useEffect(() => {
    if (running) {
      wasRunning.current = true;
      return;
    }
    if (wasRunning.current) {
      wasRunning.current = false;
      setPolling(false);
      runs.reload();
      overview.reload();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [running]);

  const runPipeline = async () => {
    setRequestError(null);
    setBusy(true);
    try {
      await api.triggerRefresh();
      setPolling(true);
      pushToast({ kind: 'info', title: 'Pipeline refresh started', message: 'Ingesting sources and rebuilding marts. Runs update automatically.' });
      overview.reload();
    } catch (error) {
      if (error instanceof ApiRequestError && error.status === 409) {
        setPolling(true);
        pushToast({ kind: 'warning', title: 'A refresh is already running', message: 'Waiting for the current pipeline run to finish.' });
        overview.reload();
      } else {
        const message = errorToMessage(error);
        setRequestError(message);
        pushToast({ kind: 'error', title: 'Could not start the pipeline', message });
      }
    } finally {
      setBusy(false);
    }
  };

  const selectRun = (runId: number) => {
    setSelectedRunId(runId);
    const next = new URLSearchParams(searchParams);
    next.set('run', String(runId));
    setSearchParams(next, { replace: true });
  };

  const closeRun = () => {
    setSelectedRunId(null);
    const next = new URLSearchParams(searchParams);
    next.delete('run');
    setSearchParams(next, { replace: true });
  };

  const refreshAll = () => {
    runs.reload();
    overview.reload();
  };

  const latestByJob = useMemo(() => {
    const map = new Map<string, RunSummary>();
    for (const run of allRuns) {
      if (!map.has(run.jobName)) {
        map.set(run.jobName, run);
      }
    }
    return map;
  }, [allRuns]);

  const flowSteps: StepItem[] = FLOW_JOBS.map((job) => {
    const latest = latestByJob.get(job.jobName);
    return {
      key: job.jobName,
      name: job.title,
      status: latest ? latest.status : 'PENDING',
      meta: latest
        ? `${formatRunId(latest.id)} · ${formatInteger(latest.writeCount)} written · ${formatDuration(latest.durationMs)}`
        : 'No run yet',
      description: job.description,
    };
  });

  const counts = useMemo(() => {
    const base: Record<StatusFilter, number> = { ALL: allRuns.length, SUCCESS: 0, WARN: 0, FAILED: 0, RUNNING: 0 };
    for (const run of allRuns) {
      base[run.status] += 1;
    }
    return base;
  }, [allRuns]);

  const filteredRuns = useMemo(() => {
    const now = Date.now();
    return allRuns.filter((run) => {
      if (statusFilter !== 'ALL' && run.status !== statusFilter) {
        return false;
      }
      if (timeRange !== 'all') {
        const started = new Date(run.startedAt).getTime();
        if (Number.isNaN(started) || now - started > RANGE_MS[timeRange]) {
          return false;
        }
      }
      return true;
    });
  }, [allRuns, statusFilter, timeRange]);

  const lastRefresh = overview.data?.lastRefresh;
  const hasFilters = statusFilter !== 'ALL' || timeRange !== 'all';

  return (
    <div className="page">
      <PageHeader
        eyebrow="ORCHESTRATION / PIPELINE"
        title="Pipeline runs"
        description="Trigger the four-job refresh, follow step metrics and inspect journaled run events for each execution."
        actions={
          <>
            <button type="button" className="btn btn-primary" onClick={() => void runPipeline()} disabled={refreshBusy} aria-busy={refreshBusy}>
              {refreshBusy ? <SpinnerIcon size={16} /> : <PlayIcon size={16} />}
              {refreshBusy ? 'Running pipeline…' : 'Run pipeline'}
            </button>
            <button type="button" className="btn btn-secondary" onClick={refreshAll} disabled={runs.loading || active}>
              <RefreshIcon size={16} />
              Refresh
            </button>
          </>
        }
      />

      {runs.error && !data ? <ErrorBanner message={runs.error} onRetry={refreshAll} /> : null}
      {runs.error && data ? <ErrorBanner title="Showing last loaded runs" message={runs.error} onRetry={refreshAll} /> : null}
      {requestError ? <ErrorBanner title="Refresh request failed" message={requestError} onRetry={() => void runPipeline()} /> : null}

      {active ? (
        <InfoBanner tone="info" title="Pipeline refresh in progress">
          <span className="banner-inline">
            <SpinnerIcon size={14} /> Running the four Spring Batch jobs sequentially. The run list refreshes automatically.
          </span>
        </InfoBanner>
      ) : null}

      {lastRefresh ? (
        <section className="card run-banner" aria-label="Latest pipeline status">
          <div className="run-banner-top">
            <div className="run-banner-main">
              <StatusPill status={lastRefresh.status} />
              <span className="mono run-banner-id">{formatRunId(lastRefresh.runId ?? 0)}</span>
              <span className="run-banner-text">
                {jobLabel(lastRefresh.jobName)} · {formatDateTime(lastRefresh.finishedAt ?? lastRefresh.startedAt)} ·{' '}
                {formatDuration(lastRefresh.durationMs)} · Trigger {triggerLabel(lastRefresh.trigger)}
              </span>
            </div>
            <span className="run-banner-badge">
              <ClockIcon size={14} /> Latest build
            </span>
          </div>
          <p className="run-banner-message">{lastRefresh.message ?? 'No message recorded.'}</p>
        </section>
      ) : null}

      <section className="card flow-card" aria-label="Pipeline flow">
        <div className="card-header">
          <div>
            <h2 className="card-title">Pipeline flow</h2>
            <p className="card-subtitle">
              Three chunk-oriented ingest jobs (skip-tolerant, transactional chunk writers) followed by a transactional mart and
              data-quality build.
            </p>
          </div>
          <span className="pill pill-neutral">
            <span className="pill-dot" aria-hidden="true" />
            Standalone runner
          </span>
        </div>
        <Stepper steps={flowSteps} ariaLabel="Pipeline jobs" />
        <div className="flow-note">
          <p>
            <strong>Standalone vs SCDF:</strong> this live demo runs the jobs in-process through{' '}
            <code className="code-inline">POST /api/pipeline/refresh</code> with a single-flight guard (409 while a refresh is
            running). The same jobs are packaged in <code className="code-inline">batch-runner</code> as a Spring Cloud Task app
            and registered for Spring Cloud Data Flow 2.11.5 with <code className="code-inline">--bootVersion 3</code>; the
            registration and launch scripts live in <code className="code-inline">scdf/</code>. SCDF is not connected in this
            live demo.
          </p>
        </div>
      </section>

      <section className="card table-card" aria-label="Run history">
        <div className="table-toolbar table-toolbar-stack">
          <div className="toolbar-filters">
            <div className="filter-pills" role="group" aria-label="Filter runs by status">
              {STATUS_FILTERS.filter((filter) => filter.value !== 'RUNNING' || counts.RUNNING > 0).map((filter) => (
                <button
                  key={filter.value}
                  type="button"
                  className={`filter-pill${statusFilter === filter.value ? ' active' : ''}`}
                  aria-pressed={statusFilter === filter.value}
                  onClick={() => setStatusFilter(filter.value)}
                >
                  {filter.label}
                  <span className="filter-count mono">{counts[filter.value]}</span>
                </button>
              ))}
            </div>
            <div className="select-field">
              <label className="sr-only" htmlFor="run-time-range">
                Date range
              </label>
              <select
                id="run-time-range"
                className="select select-sm"
                value={timeRange}
                onChange={(event) => setTimeRange(event.target.value as TimeRange)}
              >
                <option value="all">Any time</option>
                <option value="1h">Last hour</option>
                <option value="24h">Last 24 hours</option>
                <option value="7d">Last 7 days</option>
              </select>
            </div>
          </div>
          <div className="toolbar-right">
            <span className="result-count" aria-live="polite">
              {formatInteger(filteredRuns.length)} of {formatInteger(allRuns.length)} runs
            </span>
          </div>
        </div>

        {!data && runs.loading ? <TableSkeleton rows={6} label="Loading pipeline runs" /> : null}

        {data && allRuns.length === 0 ? (
          <EmptyState
            icon={<PipelineIcon size={22} />}
            title="No pipeline runs yet"
            description="Run the pipeline to ingest sources, build the marts and populate the run journal."
            action={
              <button type="button" className="btn btn-primary" onClick={() => void runPipeline()} disabled={refreshBusy}>
                {refreshBusy ? <SpinnerIcon size={16} /> : <PlayIcon size={16} />}
                {refreshBusy ? 'Running pipeline…' : 'Run pipeline'}
              </button>
            }
          />
        ) : null}

        {data && allRuns.length > 0 && filteredRuns.length === 0 ? (
          <EmptyState
            icon={<PipelineIcon size={22} />}
            title="No runs match these filters"
            description="Try another status or date range."
            action={
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => {
                  setStatusFilter('ALL');
                  setTimeRange('all');
                }}
              >
                Clear filters
              </button>
            }
          />
        ) : null}

        {data && filteredRuns.length > 0 ? (
          <div className="table-scroll">
            <table className="data-table runs-table">
              <thead>
                <tr>
                  <th scope="col">Run</th>
                  <th scope="col">Job</th>
                  <th scope="col">Trigger</th>
                  <th scope="col">Status</th>
                  <th scope="col">Started</th>
                  <th scope="col" className="num">Duration</th>
                  <th scope="col" className="num">Read</th>
                  <th scope="col" className="num">Write</th>
                  <th scope="col" className="num">Skipped</th>
                  <th scope="col">Message</th>
                  <th scope="col" aria-label="Open run" />
                </tr>
              </thead>
              <tbody>
                {filteredRuns.map((run) => (
                  <tr key={run.id} className="clickable-row" onClick={() => selectRun(run.id)}>
                    <td className="mono run-id-cell">{formatRunId(run.id)}</td>
                    <td>
                      <span className="cell-strong">{jobLabel(run.jobName)}</span>
                      <span className="cell-sub mono">{run.jobName}</span>
                    </td>
                    <td>
                      <span className="trigger-chip mono">{triggerLabel(run.trigger)}</span>
                    </td>
                    <td>
                      <StatusPill status={run.status} />
                    </td>
                    <td>{formatDateTime(run.startedAt)}</td>
                    <td className="num mono">{formatDuration(run.durationMs)}</td>
                    <td className="num mono">{formatInteger(run.readCount)}</td>
                    <td className="num mono">{formatInteger(run.writeCount)}</td>
                    <td className="num mono">{formatInteger(run.skippedCount)}</td>
                    <td className="message-cell" title={run.message ?? ''}>
                      {run.message ?? EMPTY_VALUE}
                    </td>
                    <td className="cell-action">
                      <button
                        type="button"
                        className="row-action"
                        aria-label={`View run ${formatRunId(run.id)}`}
                        onClick={(event) => {
                          event.stopPropagation();
                          selectRun(run.id);
                        }}
                      >
                        <ChevronRightIcon size={18} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : null}

        {data && allRuns.length > 0 ? (
          <div className="table-footer table-footer-plain">
            <p className="pagination-summary">
              Showing <span className="mono">{formatInteger(filteredRuns.length)}</span> of{' '}
              <span className="mono">{formatInteger(allRuns.length)}</span> most recent runs
            </p>
            <p className="pagination-summary">
              {hasFilters ? 'Filters applied · ' : ''}
              Row click opens step metrics and the run log
            </p>
          </div>
        ) : null}
      </section>

      {selectedRunId != null ? (
        <RunDetailDrawer key={selectedRunId} runId={selectedRunId} onClose={closeRun} />
      ) : null}
    </div>
  );
}
