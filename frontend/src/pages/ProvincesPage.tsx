import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { PageHeader } from '../components/PageHeader';
import { ChartSkeleton, EmptyState, ErrorBanner, TableSkeleton } from '../components/States';
import { ChartTooltip } from '../components/ChartBits';
import { ArrowRightIcon, RefreshIcon, SearchIcon, XIcon } from '../components/Icons';
import { api } from '../lib/api';
import {
  EMPTY_VALUE,
  formatInteger,
  formatPrice,
  formatScore,
  provinceName,
  scoreTone,
} from '../lib/format';
import { useApiResource } from '../lib/useApiResource';
import type { ProvinceSummary } from '../lib/types';

const TOP_N = 12;

type ChartMode = 'fuel' | 'opportunity';

function ProvinceChart({ provinces, mode }: { provinces: ProvinceSummary[]; mode: ChartMode }) {
  const rows = useMemo(() => {
    const sorted = [...provinces].sort((a, b) => {
      if (mode === 'fuel') {
        return b.fuelStationCount - a.fuelStationCount || provinceName(a.province).localeCompare(provinceName(b.province));
      }
      return b.avgOpportunityScore - a.avgOpportunityScore || provinceName(a.province).localeCompare(provinceName(b.province));
    });
    return sorted.slice(0, TOP_N);
  }, [provinces, mode]);
  const height = Math.max(260, rows.length * 34 + 24);

  return (
    <div className="chart-area" role="img" aria-label={mode === 'fuel' ? 'Grouped horizontal bar chart of average diesel and petrol 95 prices for the top provinces' : 'Horizontal bar chart of average opportunity score for the top provinces'}>
      <ResponsiveContainer width="100%" height={height}>
        <BarChart
          data={rows}
          layout="vertical"
          margin={{ top: 4, right: 20, bottom: 4, left: 8 }}
          barGap={2}
          barCategoryGap="24%"
        >
          <CartesianGrid strokeDasharray="3 3" stroke="#E4DFD4" horizontal={false} />
          <XAxis
            type="number"
            domain={mode === 'opportunity' ? [0, 100] : ['auto', 'auto']}
            tick={{ fill: '#4B3668', fontSize: 11 }}
            axisLine={{ stroke: '#E4DFD4' }}
            tickLine={false}
            tickFormatter={(value: number) => (mode === 'opportunity' ? String(value) : formatScore(value, 2))}
          />
          <YAxis
            type="category"
            dataKey="province"
            width={128}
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
                valueFormatter={(value) => (mode === 'fuel' ? formatPrice(value) : `${formatScore(value, 1)} / 100`)}
              />
            }
          />
          {mode === 'fuel' ? (
            <>
              <Bar dataKey="avgDieselPrice" name="Avg diesel" fill="#6A1B9A" radius={[0, 4, 4, 0]} barSize={10} isAnimationActive={false} />
              <Bar dataKey="avgPetrol95Price" name="Avg petrol 95" fill="#F5C400" stroke="#B08A00" strokeWidth={1} radius={[0, 4, 4, 0]} barSize={10} isAnimationActive={false} />
            </>
          ) : (
            <Bar dataKey="avgOpportunityScore" name="Avg opportunity score" fill="#6A1B9A" radius={[0, 4, 4, 0]} barSize={14} isAnimationActive={false} />
          )}
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}

function ProvinceTable({
  rows,
  onOpenProvince,
}: {
  rows: ProvinceSummary[];
  onOpenProvince: (province: ProvinceSummary) => void;
}) {
  return (
    <div className="table-scroll">
      <table className="data-table provinces-table">
        <thead>
          <tr>
            <th scope="col">Province</th>
            <th scope="col" className="num">Municipalities</th>
            <th scope="col" className="num">Population</th>
            <th scope="col" className="num">Companies</th>
            <th scope="col" className="num">Stations</th>
            <th scope="col" className="num">Avg diesel</th>
            <th scope="col" className="num">Avg petrol 95</th>
            <th scope="col" className="num">Avg opportunity</th>
            <th scope="col">Top municipality</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((province) => (
            <tr key={province.province} className="clickable-row" onClick={() => onOpenProvince(province)}>
              <td>
                <span className="cell-strong">{provinceName(province.province)}</span>
                <span className="cell-sub mono">{province.provinceCode}</span>
              </td>
              <td className="num mono">{formatInteger(province.municipalityCount)}</td>
              <td className="num mono">{formatInteger(province.population)}</td>
              <td className="num mono">{formatInteger(province.companies)}</td>
              <td className="num mono">{formatInteger(province.fuelStationCount)}</td>
              <td className="num mono">{formatPrice(province.avgDieselPrice)}</td>
              <td className="num mono">{formatPrice(province.avgPetrol95Price)}</td>
              <td className="num">
                <span className="score-cell">
                  <span className={`score-pill score-${scoreTone(province.avgOpportunityScore)}`}>
                    {formatScore(province.avgOpportunityScore, 1)}
                  </span>
                  <span className="score-bar" aria-hidden="true">
                    <span
                      className={`score-bar-fill score-bar-${scoreTone(province.avgOpportunityScore)}`}
                      style={{ width: `${Math.max(0, Math.min(100, province.avgOpportunityScore))}%` }}
                    />
                  </span>
                </span>
              </td>
              <td>
                <span className="cell-strong">{province.topMunicipality ?? EMPTY_VALUE}</span>
                {province.topOpportunityScore != null ? (
                  <span className="cell-sub">Top score {formatScore(province.topOpportunityScore, 1)}</span>
                ) : null}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function ProvincesPage() {
  const navigate = useNavigate();
  const provinces = useApiResource(() => api.provinces(), []);
  const [mode, setMode] = useState<ChartMode>('fuel');
  const [chartView, setChartView] = useState<'chart' | 'table'>('chart');
  const [filter, setFilter] = useState('');

  const data = provinces.data;
  const rows = useMemo(() => {
    if (!data) {
      return [];
    }
    const term = filter.trim().toLowerCase();
    if (!term) {
      return data;
    }
    return data.filter(
      (province) =>
        province.province.toLowerCase().includes(term) ||
        (province.topMunicipality ?? '').toLowerCase().includes(term),
    );
  }, [data, filter]);

  const insights = useMemo(() => {
    if (!data || data.length === 0) {
      return null;
    }
    const bestOpportunity = [...data].sort((a, b) => b.avgOpportunityScore - a.avgOpportunityScore)[0];
    const highestDiesel = [...data]
      .filter((p) => p.avgDieselPrice != null)
      .sort((a, b) => (b.avgDieselPrice ?? 0) - (a.avgDieselPrice ?? 0))[0];
    const highestPetrol = [...data]
      .filter((p) => p.avgPetrol95Price != null)
      .sort((a, b) => (b.avgPetrol95Price ?? 0) - (a.avgPetrol95Price ?? 0))[0];
    return { bestOpportunity, highestDiesel, highestPetrol };
  }, [data]);

  const openProvince = (province: ProvinceSummary) => {
    navigate(`/territories?province=${encodeURIComponent(province.province)}`);
  };

  const chartRows = useMemo(() => {
    if (!data || data.length === 0) {
      return [];
    }
    const sorted = [...data].sort((a, b) =>
      mode === 'fuel' ? b.fuelStationCount - a.fuelStationCount : b.avgOpportunityScore - a.avgOpportunityScore,
    );
    return sorted.slice(0, TOP_N);
  }, [data, mode]);

  return (
    <div className="page">
      <PageHeader
        eyebrow="EXPLORE / PROVINCES"
        title="Provinces"
        description="Province-level rollups of population, companies, fuel coverage and opportunity. Compare fuel prices and average opportunity across Spain."
        actions={
          <button type="button" className="btn btn-secondary" onClick={provinces.reload} disabled={provinces.loading}>
            <RefreshIcon size={16} />
            Refresh
          </button>
        }
      />

      {provinces.error && !data ? <ErrorBanner message={provinces.error} onRetry={provinces.reload} /> : null}
      {provinces.error && data ? <ErrorBanner title="Showing last loaded data" message={provinces.error} onRetry={provinces.reload} /> : null}

      {!data && provinces.loading ? (
        <>
          <div className="card">
            <ChartSkeleton label="Loading province comparison" />
          </div>
          <TableSkeleton rows={8} label="Loading provinces" />
        </>
      ) : null}

      {data && data.length === 0 ? (
        <div className="card">
          <EmptyState
            icon={<SearchIcon size={22} />}
            title="No province data yet"
            description="Run the pipeline from the overview to build the province mart."
            action={
              <button type="button" className="btn btn-primary" onClick={() => navigate('/')}>
                Go to overview
              </button>
            }
          />
        </div>
      ) : null}

      {data && data.length > 0 && insights ? (
        <>
          <div className="insight-strip" aria-label="Province highlights">
            <div className="insight-card">
              <p className="eyebrow">PROVINCES</p>
              <p className="insight-value mono">{formatInteger(data.length)}</p>
              <p className="insight-label">Province summaries in the mart</p>
            </div>
            <div className="insight-card">
              <p className="eyebrow">HIGHEST OPPORTUNITY</p>
              <p className="insight-value">{provinceName(insights.bestOpportunity.province)}</p>
              <p className="insight-label">
                Average score <span className="mono">{formatScore(insights.bestOpportunity.avgOpportunityScore, 1)}</span> / 100
              </p>
            </div>
            <div className="insight-card">
              <p className="eyebrow">HIGHEST AVG DIESEL</p>
              <p className="insight-value">
                {insights.highestDiesel ? provinceName(insights.highestDiesel.province) : EMPTY_VALUE}
              </p>
              <p className="insight-label mono">{insights.highestDiesel ? formatPrice(insights.highestDiesel.avgDieselPrice) : EMPTY_VALUE}</p>
            </div>
            <div className="insight-card">
              <p className="eyebrow">HIGHEST AVG PETROL 95</p>
              <p className="insight-value">
                {insights.highestPetrol ? provinceName(insights.highestPetrol.province) : EMPTY_VALUE}
              </p>
              <p className="insight-label mono">{insights.highestPetrol ? formatPrice(insights.highestPetrol.avgPetrol95Price) : EMPTY_VALUE}</p>
            </div>
          </div>

          <section className="card chart-card" aria-label="Province comparison chart">
            <div className="card-header">
              <div>
                <h2 className="card-title">Province comparison</h2>
                <p className="card-subtitle">
                  {mode === 'fuel'
                    ? `Average diesel and petrol 95 prices (€/L) — top ${Math.min(TOP_N, data.length)} provinces by fuel stations`
                    : `Average opportunity score (0–100) — top ${Math.min(TOP_N, data.length)} provinces`}
                </p>
              </div>
              <div className="segmented" role="group" aria-label="Chart metric">
                <button
                  type="button"
                  className={`segmented-btn${mode === 'fuel' ? ' active' : ''}`}
                  aria-pressed={mode === 'fuel'}
                  onClick={() => setMode('fuel')}
                >
                  Fuel prices
                </button>
                <button
                  type="button"
                  className={`segmented-btn${mode === 'opportunity' ? ' active' : ''}`}
                  aria-pressed={mode === 'opportunity'}
                  onClick={() => setMode('opportunity')}
                >
                  Opportunity score
                </button>
              </div>
            </div>

            <div className="chart-card-body">
              {chartView === 'chart' ? (
                <ProvinceChart provinces={data} mode={mode} />
              ) : (
                <div className="chart-table-wrap table-scroll">
                  <table className="data-table compact-table">
                    <thead>
                      <tr>
                        <th scope="col">Province</th>
                        <th scope="col" className="num">Stations</th>
                        <th scope="col" className="num">Avg diesel</th>
                        <th scope="col" className="num">Avg petrol 95</th>
                        <th scope="col" className="num">Avg opportunity</th>
                      </tr>
                    </thead>
                    <tbody>
                      {chartRows.map((province) => (
                        <tr key={province.province}>
                          <td>{provinceName(province.province)}</td>
                          <td className="num mono">{formatInteger(province.fuelStationCount)}</td>
                          <td className="num mono">{formatPrice(province.avgDieselPrice)}</td>
                          <td className="num mono">{formatPrice(province.avgPetrol95Price)}</td>
                          <td className="num mono">{formatScore(province.avgOpportunityScore, 1)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>

            <div className="chart-footer">
              <div className="chart-legend" aria-label="Legend">
                {mode === 'fuel' ? (
                  <>
                    <span className="legend-item">
                      <span className="legend-dot" style={{ background: '#6A1B9A' }} aria-hidden="true" />
                      Avg diesel
                    </span>
                    <span className="legend-item">
                      <span className="legend-dot legend-dot-yellow" style={{ background: '#F5C400' }} aria-hidden="true" />
                      Avg petrol 95
                    </span>
                  </>
                ) : (
                  <span className="legend-item">
                    <span className="legend-dot" style={{ background: '#6A1B9A' }} aria-hidden="true" />
                    Avg opportunity score
                  </span>
                )}
              </div>
              <button type="button" className="btn btn-ghost btn-inline" onClick={() => setChartView(chartView === 'chart' ? 'table' : 'chart')}>
                {chartView === 'chart' ? 'View as table' : 'View as chart'}
              </button>
            </div>
          </section>

          <section className="card table-card" aria-label="Provinces table">
            <div className="table-toolbar">
              <div className="toolbar-left">
                <div className="search-field">
                  <span className="search-icon" aria-hidden="true">
                    <SearchIcon size={16} />
                  </span>
                  <label className="sr-only" htmlFor="province-search">
                    Search provinces
                  </label>
                  <input
                    id="province-search"
                    type="search"
                    value={filter}
                    onChange={(event) => setFilter(event.target.value)}
                    placeholder="Search province or top municipality…"
                    autoComplete="off"
                  />
                  {filter ? (
                    <button type="button" className="search-clear" aria-label="Clear province search" onClick={() => setFilter('')}>
                      <XIcon size={14} />
                    </button>
                  ) : null}
                </div>
              </div>
              <div className="toolbar-right">
                <span className="result-count" aria-live="polite">
                  {formatInteger(rows.length)} province{rows.length === 1 ? '' : 's'}
                </span>
              </div>
            </div>

            {rows.length === 0 ? (
              <EmptyState
                icon={<SearchIcon size={22} />}
                title="No results match these filters"
                description="No province matches your search."
                action={
                  <button type="button" className="btn btn-secondary" onClick={() => setFilter('')}>
                    Clear search
                  </button>
                }
              />
            ) : (
              <ProvinceTable rows={rows} onOpenProvince={openProvince} />
            )}
            <div className="table-footer table-footer-plain">
              <Link className="link-inline" to="/territories">
                Open Territories <ArrowRightIcon size={12} />
              </Link>
              <p className="pagination-summary">Click a province to open its municipalities in Territories.</p>
            </div>
          </section>
        </>
      ) : null}
    </div>
  );
}
