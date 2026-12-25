import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Bar, BarChart, CartesianGrid, Cell, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { PageHeader } from '../components/PageHeader';
import { KpiCard } from '../components/KpiCard';
import { StatusPill } from '../components/StatusPill';
import { ChartSkeleton, EmptyState, ErrorBanner, InfoBanner, KpiSkeleton, TableSkeleton } from '../components/States';
import { ChartTooltip } from '../components/ChartBits';
import { useToast } from '../components/Toast';
import {
  AlertTriangleIcon,
  ArrowRightIcon,
  ChevronRightIcon,
  DatabaseIcon,
  ExternalLinkIcon,
  LayersIcon,
  PipelineIcon,
  PlayIcon,
  QualityIcon,
  RefreshIcon,
  SpinnerIcon,
} from '../components/Icons';
import { api, ApiRequestError } from '../lib/api';
import {
  EMPTY_VALUE,
  errorToMessage,
  formatCompact,
  formatDateTime,
  formatInteger,
  formatPercent,
  formatPrice,
  formatRunId,
  formatScore,
  jobLabel,
  provinceName,
  statusLabel,
} from '../lib/format';
import { useApiResource, usePolling } from '../lib/useApiResource';
import type { ProvinceHighlight, TopMunicipality } from '../lib/types';

const DONUT_COLORS = { pass: '#1C7C54', warn: '#F5C400', fail: '#B42318' };

function SourceStrip({ sources }: { sources: Array<{ key: string; name: string; dataset: string; latestMode: string; fetchedAt: string | null; rowCount: number | null; skippedCount: number | null; latestYear: number | null; sourceUrl: string }> }) {
  return (
    <section className="card source-strip" aria-label="Source status">
      <div className="card-header">
        <div>
          <h2 className="card-title">Source status</h2>
          <p className="card-subtitle">Latest curated snapshot of each public source. Jobs read these in snapshot mode or fetch the live endpoints in live mode.</p>
        </div>
        <span className="pill pill-neutral">
          <span className="pill-dot" aria-hidden="true" />
          INE + MITECO
        </span>
      </div>
      <div className="source-grid">
        {sources.map((source) => {
          const hasSnapshot = source.rowCount != null && source.rowCount > 0;
          return (
            <article className="source-item" key={source.key}>
              <div className="source-item-head">
                <div>
                  <p className="source-name">{source.name}</p>
                  <p className="source-dataset">{source.dataset}</p>
                </div>
                <StatusPill status={hasSnapshot ? 'PASS' : 'WARN'} label={hasSnapshot ? (source.latestMode === 'live' ? 'Live' : 'Snapshot') : 'Pending'} pulse={false} />
              </div>
              <dl className="source-stats">
                <div>
                  <dt>Rows</dt>
                  <dd className="mono">{source.rowCount == null ? EMPTY_VALUE : formatInteger(source.rowCount)}</dd>
                </div>
                <div>
                  <dt>Latest year</dt>
                  <dd className="mono">{source.latestYear ?? EMPTY_VALUE}</dd>
                </div>
                <div>
                  <dt>Skipped</dt>
                  <dd className="mono">{source.skippedCount == null ? EMPTY_VALUE : formatInteger(source.skippedCount)}</dd>
                </div>
              </dl>
              <div className="source-item-foot">
                <span className="card-meta">Fetched {formatDateTime(source.fetchedAt)}</span>
                <a className="link-inline" href={source.sourceUrl} target="_blank" rel="noreferrer">
                  Source <ExternalLinkIcon size={12} />
                </a>
              </div>
            </article>
          );
        })}
      </div>
      <p className="card-footnote">
        Attribution: INE tables 29005 &amp; 4721 (CC BY 4.0) · MITECO Precios de Carburantes (Spanish public-sector reuse policy).
      </p>
    </section>
  );
}

function ProvinceOpportunityChart({ provinces }: { provinces: ProvinceHighlight[] }) {
  const [view, setView] = useState<'chart' | 'table'>('chart');
  if (provinces.length === 0) {
    return <EmptyState icon={<LayersIcon size={22} />} title="No province data yet" description="Run the pipeline to build province summaries." compact />;
  }
  return (
    <div className="chart-card-inner">
      <div className="chart-card-body">
        {view === 'chart' ? (
          <div className="chart-area" role="img" aria-label="Horizontal bar chart of average opportunity score for the top provinces">
            <ResponsiveContainer width="100%" height={252}>
              <BarChart data={provinces} layout="vertical" margin={{ top: 4, right: 24, bottom: 4, left: 8 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E4DFD4" horizontal={false} />
                <XAxis type="number" domain={[0, 100]} tick={{ fill: '#4B3668', fontSize: 11 }} axisLine={{ stroke: '#E4DFD4' }} tickLine={false} />
                <YAxis
                  type="category"
                  dataKey="province"
                  width={118}
                  tick={{ fill: '#4B3668', fontSize: 11 }}
                  axisLine={false}
                  tickLine={false}
                  tickFormatter={(value: string) => provinceName(value)}
                />
                <Tooltip
                  cursor={{ fill: 'rgba(244, 241, 233, 0.7)' }}
                  content={
                    <ChartTooltip
                      labelFormatter={(label) => provinceName(label)}
                      valueFormatter={(value) => `${formatScore(value, 1)} / 100`}
                    />
                  }
                />
                <Bar dataKey="avgOpportunityScore" name="Avg opportunity score" fill="#6A1B9A" radius={[0, 4, 4, 0]} barSize={18} isAnimationActive={false} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        ) : (
          <div className="chart-table-wrap table-scroll">
            <table className="data-table compact-table">
              <thead>
                <tr>
                  <th scope="col">Province</th>
                  <th scope="col" className="num">Municipalities</th>
                  <th scope="col" className="num">Population</th>
                  <th scope="col" className="num">Avg opportunity</th>
                </tr>
              </thead>
              <tbody>
                {provinces.map((province) => (
                  <tr key={province.province}>
                    <td>{provinceName(province.province)}</td>
                    <td className="num mono">{formatInteger(province.municipalityCount)}</td>
                    <td className="num mono">{formatInteger(province.population)}</td>
                    <td className="num mono">{formatScore(province.avgOpportunityScore, 1)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      <div className="chart-footer">
        <span className="card-meta">Source: mart_province_summary · top 6 provinces by average opportunity score</span>
        <button type="button" className="btn btn-ghost btn-inline" onClick={() => setView(view === 'chart' ? 'table' : 'chart')}>
          {view === 'chart' ? 'View as table' : 'View as chart'}
        </button>
      </div>
    </div>
  );
}

function QualityDonut({ quality }: { quality: { total: number; pass: number; warn: number; fail: number; passRate: number } }) {
  if (quality.total === 0) {
    return (
      <EmptyState
        icon={<QualityIcon size={22} />}
        title="No quality checks yet"
        description="Run the pipeline to evaluate the 12 data-quality rules."
        compact
      />
    );
  }
  const data = [
    { name: 'Pass', value: quality.pass, color: DONUT_COLORS.pass },
    { name: 'Warning', value: quality.warn, color: DONUT_COLORS.warn },
    { name: 'Fail', value: quality.fail, color: DONUT_COLORS.fail },
  ];
  return (
    <div className="quality-donut">
      <div className="donut-wrap" role="img" aria-label={`${quality.pass} of ${quality.total} quality checks passing (${formatPercent(quality.passRate)}).`}>
        <ResponsiveContainer width="100%" height={196}>
          <PieChart>
            <Pie
              data={data}
              dataKey="value"
              nameKey="name"
              cx="50%"
              cy="50%"
              innerRadius={58}
              outerRadius={84}
              paddingAngle={2}
              stroke="#FFFFFF"
              strokeWidth={2}
              isAnimationActive={false}
            >
              {data.map((entry) => (
                <Cell key={entry.name} fill={entry.color} />
              ))}
            </Pie>
            <Tooltip content={<ChartTooltip valueFormatter={(value, name) => `${value} ${name.toLowerCase()} checks`} />} />
          </PieChart>
        </ResponsiveContainer>
        <div className="donut-center" aria-hidden="true">
          <span className="donut-value">{formatPercent(quality.passRate)}</span>
          <span className="donut-label">checks passing</span>
        </div>
      </div>
      <ul className="donut-legend">
        <li>
          <span className="legend-dot" style={{ background: DONUT_COLORS.pass }} aria-hidden="true" />
          <span className="legend-name">Pass</span>
          <span className="legend-value mono">{quality.pass}</span>
        </li>
        <li>
          <span className="legend-dot" style={{ background: DONUT_COLORS.warn }} aria-hidden="true" />
          <span className="legend-name">Warning</span>
          <span className="legend-value mono">{quality.warn}</span>
        </li>
        <li>
          <span className="legend-dot" style={{ background: DONUT_COLORS.fail }} aria-hidden="true" />
          <span className="legend-name">Fail</span>
          <span className="legend-value mono">{quality.fail}</span>
        </li>
      </ul>
      <p className="card-meta donut-total">Total checks: {quality.total}</p>
      <Link to="/data-quality" className="link-inline">
        Open Data Quality <ArrowRightIcon size={14} />
      </Link>
    </div>
  );
}

function TopOpportunitiesTable({ rows, onOpen }: { rows: TopMunicipality[]; onOpen: (row: TopMunicipality) => void }) {
  if (rows.length === 0) {
    return (
      <EmptyState
        icon={<DatabaseIcon size={22} />}
        title="No territories scored yet"
        description="Run the pipeline to ingest sources and build the opportunity mart."
        compact
      />
    );
  }
  return (
    <div className="table-scroll">
      <table className="data-table compact-table">
        <thead>
          <tr>
            <th scope="col">Municipality</th>
            <th scope="col">Province</th>
            <th scope="col" className="num">Population</th>
            <th scope="col" className="num">Companies</th>
            <th scope="col" className="num">Stations</th>
            <th scope="col" className="num">Diesel</th>
            <th scope="col" className="num">Opportunity</th>
            <th scope="col" aria-label="Open" />
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row.municipalityCode} className="clickable-row" onClick={() => onOpen(row)}>
              <td>
                <span className="cell-strong">{row.municipalityName}</span>
                <span className="cell-sub mono">{row.municipalityCode}</span>
              </td>
              <td>{provinceName(row.province)}</td>
              <td className="num mono">{formatInteger(row.population)}</td>
              <td className="num mono">{formatInteger(row.companies)}</td>
              <td className="num mono">{formatInteger(row.fuelStationCount)}</td>
              <td className="num mono">{formatPrice(row.avgDieselPrice)}</td>
              <td className="num">
                <span className={`score-pill score-${row.opportunityScore >= 70 ? 'high' : row.opportunityScore >= 40 ? 'mid' : 'low'}`}>
                  {formatScore(row.opportunityScore, 1)}
                </span>
              </td>
              <td className="cell-action">
                <button
                  type="button"
                  className="row-action"
                  aria-label={`Open ${row.municipalityName} in Territories`}
                  onClick={(event) => {
                    event.stopPropagation();
                    onOpen(row);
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
  );
}

const LINEAGE_STEPS = [
  {
    icon: <DatabaseIcon size={18} />,
    title: 'Public sources',
    detail: 'INE population (29005) · INE companies (4721) · MITECO fuel stations. Snapshot or live fetch.',
  },
  {
    icon: <PipelineIcon size={18} />,
    title: 'Spring Batch jobs',
    detail: 'Three chunk-oriented ingest jobs with skip accounting, then a transactional mart + DQ build.',
  },
  {
    icon: <LayersIcon size={18} />,
    title: 'Marts & quality',
    detail: 'Territory opportunity scores (0–100), province summaries and 12 data-quality rules.',
  },
  {
    icon: <QualityIcon size={18} />,
    title: 'Ops console',
    detail: 'REST API + this React console: overview, territories, provinces, pipelines and quality.',
  },
];

export function OverviewPage() {
  const navigate = useNavigate();
  const { pushToast } = useToast();
  const overview = useApiResource(() => api.overview(), []);
  const [refreshError, setRefreshError] = useState<string | null>(null);
  const [requestBusy, setRequestBusy] = useState(false);
  const wasRunning = useRef(false);

  const data = overview.data;
  const running = data?.refreshInProgress ?? false;
  const busy = requestBusy || running;

  usePolling(
    () => {
      void api
        .overview()
        .then((next) => overview.setData(next))
        .catch(() => undefined);
    },
    1500,
    running,
  );

  useEffect(() => {
    if (running) {
      wasRunning.current = true;
      return;
    }
    if (wasRunning.current) {
      wasRunning.current = false;
      const last = data?.lastRefresh;
      if (last) {
        if (last.status === 'FAILED') {
          pushToast({ kind: 'error', title: 'Pipeline refresh failed', message: last.message ?? 'Open the pipeline run log for details.' });
        } else if (last.status === 'WARN') {
          pushToast({ kind: 'warning', title: 'Pipeline completed with warnings', message: last.message ?? 'Review the latest data-quality checks.' });
        } else {
          pushToast({ kind: 'success', title: 'Pipeline completed', message: last.message ?? 'Marts are up to date.' });
        }
      }
      overview.reload();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [running]);

  const runPipeline = async () => {
    setRefreshError(null);
    setRequestBusy(true);
    try {
      await api.triggerRefresh();
      pushToast({ kind: 'info', title: 'Pipeline refresh started', message: 'Ingesting INE and MITECO sources, then rebuilding marts.' });
      overview.reload();
    } catch (error) {
      if (error instanceof ApiRequestError && error.status === 409) {
        pushToast({ kind: 'warning', title: 'A refresh is already running', message: 'This page will update automatically when it finishes.' });
        overview.reload();
      } else {
        const message = errorToMessage(error);
        setRefreshError(message);
        pushToast({ kind: 'error', title: 'Could not start the pipeline', message });
      }
    } finally {
      setRequestBusy(false);
    }
  };

  const openMunicipality = (row: TopMunicipality) => {
    navigate(`/territories?search=${encodeURIComponent(row.municipalityCode)}`);
  };

  return (
    <div className="page">
      <PageHeader
        eyebrow="OVERVIEW / PIPELINE OUTPUT"
        title="Territory opportunity overview"
        description="Spanish open data from INE and MITECO, curated by four Spring Batch jobs into municipality and province opportunity marts."
        actions={
          <>
            <button type="button" className="btn btn-primary" onClick={() => void runPipeline()} disabled={busy} aria-busy={busy}>
              {busy ? <SpinnerIcon size={16} /> : <PlayIcon size={16} />}
              {busy ? 'Running pipeline…' : 'Run pipeline'}
            </button>
            <button type="button" className="btn btn-secondary" onClick={overview.reload} disabled={overview.loading}>
              <RefreshIcon size={16} />
              Refresh
            </button>
          </>
        }
      />

      {overview.error && !data ? <ErrorBanner message={overview.error} onRetry={overview.reload} /> : null}

      {!data && overview.loading ? (
        <>
          <KpiSkeleton />
          <div className="overview-grid">
            <div className="card">
              <ChartSkeleton label="Loading province chart" />
            </div>
            <div className="card">
              <ChartSkeleton label="Loading quality summary" />
            </div>
          </div>
          <div className="card table-card">
            <TableSkeleton rows={5} label="Loading recent pipeline runs" />
          </div>
        </>
      ) : null}

      {data ? (
        <>
          {overview.error ? (
            <ErrorBanner title="Showing last loaded data" message={overview.error} onRetry={overview.reload} />
          ) : null}
          {refreshError ? <ErrorBanner title="Refresh request failed" message={refreshError} onRetry={() => void runPipeline()} /> : null}
          {running ? (
            <InfoBanner tone="info" title="Pipeline refresh in progress">
              Ingesting INE and MITECO sources, then rebuilding marts and data-quality checks. This page updates automatically.
            </InfoBanner>
          ) : null}

          <div className="kpi-grid">
            <KpiCard
              label="Municipalities"
              value={formatInteger(data.totals.municipalities)}
              hint="Scored territory profiles in the mart"
              tone="mineral"
            />
            <KpiCard
              label="Population"
              value={formatCompact(data.totals.population)}
              hint={`${formatInteger(data.totals.population)} residents · INE latest year`}
            />
            <KpiCard
              label="Companies"
              value={formatCompact(data.totals.companies)}
              hint={`${formatInteger(data.totals.companies)} companies · CNAE total`}
            />
            <KpiCard
              label="Fuel stations"
              value={formatInteger(data.totals.fuelStations)}
              hint={`${formatInteger(data.totals.matchedFuelStations)} mapped to municipalities`}
            />
            <KpiCard
              label="Avg diesel price"
              value={formatPrice(data.totals.avgDieselPrice)}
              hint={`Avg petrol 95: ${formatPrice(data.totals.avgPetrol95Price)}`}
            />
            <KpiCard
              label="Municipalities with DQ warnings"
              value={formatInteger(data.totals.municipalitiesWithWarnings)}
              hint={
                <Link to="/data-quality" className="link-inline">
                  Review data quality <ArrowRightIcon size={12} />
                </Link>
              }
              tone="warning"
            />
          </div>

          {data.totals.municipalities === 0 && !running ? (
            <InfoBanner tone="warning" title="No mart data yet">
              The mart is empty. Run the pipeline to ingest the bundled INE and MITECO snapshots and build the territory marts.
            </InfoBanner>
          ) : null}

          <SourceStrip sources={data.sources} />

          <div className="overview-grid">
            <section className="card chart-card" aria-label="Province opportunity">
              <div className="card-header">
                <div>
                  <h2 className="card-title">Province opportunity</h2>
                  <p className="card-subtitle">Average opportunity score by province (0–100) — top 6 provinces</p>
                </div>
              </div>
              <ProvinceOpportunityChart provinces={data.provinceHighlights} />
            </section>

            <section className="card chart-card" aria-label="Data quality summary">
              <div className="card-header">
                <div>
                  <h2 className="card-title">Quality status</h2>
                  <p className="card-subtitle">Latest mart build checks</p>
                </div>
              </div>
              <QualityDonut quality={data.quality} />
            </section>
          </div>

          <div className="overview-grid overview-grid-tables">
            <section className="card table-card" aria-label="Top opportunity municipalities">
              <div className="card-header card-header-padded">
                <div>
                  <h2 className="card-title">Top opportunity municipalities</h2>
                  <p className="card-subtitle">Ranked by opportunity score across eligible municipalities</p>
                </div>
                <Link to="/territories" className="btn btn-secondary">
                  Open territories
                  <ArrowRightIcon size={15} />
                </Link>
              </div>
              <TopOpportunitiesTable rows={data.topMunicipalities} onOpen={openMunicipality} />
            </section>

            <section className="card table-card" aria-label="Recent pipeline runs">
              <div className="card-header card-header-padded">
                <div>
                  <h2 className="card-title">Recent pipeline runs</h2>
                  <p className="card-subtitle">Journal of the latest job executions</p>
                </div>
                <Link to="/pipeline" className="btn btn-secondary">
                  View pipeline
                  <ArrowRightIcon size={15} />
                </Link>
              </div>
              {data.lastRefresh ? (
                <div className="recent-runs">
                  <div className="recent-run-current">
                    <div>
                      <p className="recent-run-label">Last mart build</p>
                      <p className="recent-run-job">
                        {jobLabel(data.lastRefresh.jobName)}{' '}
                        <span className="mono muted">{formatRunId(data.lastRefresh.runId ?? 0)}</span>
                      </p>
                    </div>
                    <StatusPill status={data.lastRefresh.status} />
                  </div>
                  <dl className="meta-grid">
                    <div>
                      <dt>Finished</dt>
                      <dd>{formatDateTime(data.lastRefresh.finishedAt ?? data.lastRefresh.startedAt)}</dd>
                    </div>
                    <div>
                      <dt>Duration</dt>
                      <dd className="mono">{data.lastRefresh.durationMs == null ? EMPTY_VALUE : `${formatInteger(data.lastRefresh.durationMs)} ms`}</dd>
                    </div>
                    <div>
                      <dt>Trigger</dt>
                      <dd className="mono">{data.lastRefresh.trigger}</dd>
                    </div>
                    <div>
                      <dt>Status</dt>
                      <dd>{statusLabel(data.lastRefresh.status)}</dd>
                    </div>
                  </dl>
                  {data.lastRefresh.message ? <p className="recent-run-message">{data.lastRefresh.message}</p> : null}
                </div>
              ) : (
                <EmptyState
                  icon={<PipelineIcon size={22} />}
                  title="No pipeline runs yet"
                  description="Trigger the pipeline to ingest public sources and build the marts."
                  compact
                />
              )}
              <div className="recent-runs-footer">
                <Link to="/pipeline" className="link-inline">
                  Inspect run history and step metrics <ArrowRightIcon size={12} />
                </Link>
              </div>
            </section>
          </div>

          <section className="card lineage-strip" aria-label="Data lineage">
            <div className="card-header">
              <div>
                <h2 className="card-title">How the data flows</h2>
                <p className="card-subtitle">Sources → Batch jobs → Marts &amp; DQ → Console. The same jobs run in-process or as SCDF tasks via batch-runner.</p>
              </div>
              <Link to="/pipeline" className="link-inline">
                Inspect pipeline <ArrowRightIcon size={12} />
              </Link>
            </div>
            <ol className="lineage">
              {LINEAGE_STEPS.map((step, index) => (
                <li className="lineage-step" key={step.title}>
                  <span className="lineage-icon">{step.icon}</span>
                  <div className="lineage-text">
                    <p className="lineage-title">
                      <span className="lineage-index mono">{String(index + 1).padStart(2, '0')}</span> {step.title}
                    </p>
                    <p className="lineage-detail">{step.detail}</p>
                  </div>
                  {index < LINEAGE_STEPS.length - 1 ? (
                    <span className="lineage-arrow" aria-hidden="true">
                      <ArrowRightIcon size={16} />
                    </span>
                  ) : null}
                </li>
              ))}
            </ol>
            {data.lastRefresh?.status === 'WARN' ? (
              <p className="lineage-warning">
                <AlertTriangleIcon size={14} /> Latest build completed with warnings — review the data quality checks for details.
              </p>
            ) : null}
          </section>
        </>
      ) : null}
    </div>
  );
}
