import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { PageHeader } from '../components/PageHeader';
import { StatusPill } from '../components/StatusPill';
import { Drawer } from '../components/Drawer';
import { EmptyState, ErrorBanner, TableSkeleton } from '../components/States';
import {
  ArrowUpDownIcon,
  ChevronDownIcon,
  ChevronRightIcon,
  ChevronUpIcon,
  DatabaseIcon,
  DownloadIcon,
  RefreshIcon,
  SearchIcon,
  TerritoryIcon,
  XIcon,
} from '../components/Icons';
import { api, type TerritoryQuery } from '../lib/api';
import { downloadCsv } from '../lib/csv';
import {
  EMPTY_VALUE,
  formatDateTime,
  formatDecimal,
  formatInteger,
  formatPrice,
  formatScore,
  provinceName,
  scoreTone,
} from '../lib/format';
import { useApiResource } from '../lib/useApiResource';
import type { TerritoryItem } from '../lib/types';

type SortKey = 'opportunity' | 'population' | 'companies' | 'stations' | 'diesel' | 'name';
type SortDir = 'asc' | 'desc';

const PAGE_SIZES = [10, 25, 50];
const DEFAULT_DIR: Record<SortKey, SortDir> = {
  opportunity: 'desc',
  population: 'desc',
  companies: 'desc',
  stations: 'desc',
  diesel: 'desc',
  name: 'asc',
};

function pageItems(current: number, totalPages: number): Array<number | 'ellipsis'> {
  if (totalPages <= 7) {
    return Array.from({ length: totalPages }, (_, index) => index);
  }
  const wanted = new Set<number>([0, totalPages - 1, current - 1, current, current + 1]);
  const sorted = Array.from(wanted)
    .filter((page) => page >= 0 && page < totalPages)
    .sort((a, b) => a - b);
  const result: Array<number | 'ellipsis'> = [];
  let previous = -1;
  for (const page of sorted) {
    if (page - previous > 1) {
      result.push('ellipsis');
    }
    result.push(page);
    previous = page;
  }
  return result;
}

function SortHeader({
  label,
  sortKey,
  activeSort,
  activeDir,
  onSort,
  numeric,
}: {
  label: string;
  sortKey: SortKey;
  activeSort: SortKey;
  activeDir: SortDir;
  onSort: (key: SortKey) => void;
  numeric?: boolean;
}) {
  const isActive = activeSort === sortKey;
  const ariaSort = isActive ? (activeDir === 'asc' ? 'ascending' : 'descending') : 'none';
  return (
    <th scope="col" aria-sort={ariaSort} className={numeric ? 'num' : undefined}>
      <button type="button" className={`sort-button${isActive ? ' active' : ''}`} onClick={() => onSort(sortKey)}>
        {label}
        {isActive ? (
          activeDir === 'asc' ? (
            <ChevronUpIcon size={14} />
          ) : (
            <ChevronDownIcon size={14} />
          )
        ) : (
          <ArrowUpDownIcon size={13} />
        )}
      </button>
    </th>
  );
}

function TerritoryDrawerContent({ item }: { item: TerritoryItem }) {
  const tone = scoreTone(item.opportunityScore);
  const components = [
    { label: 'Population', weight: '30%', value: item.populationScore, hint: 'Percentile rank of population' },
    { label: 'Business density', weight: '35%', value: item.businessScore, hint: 'Percentile rank of companies' },
    { label: 'Coverage gap', weight: '20%', value: item.coverageScore, hint: 'Fewer stations per 10k residents ranks higher' },
    { label: 'Price dispersion', weight: '15%', value: item.pricingScore, hint: 'Percentile rank of diesel price spread' },
  ];
  return (
    <>
      <div className="drawer-hero">
        <div>
          <p className="eyebrow">OPPORTUNITY SCORE</p>
          <p className={`drawer-score drawer-score-${tone}`}>
            {formatScore(item.opportunityScore, 1)}
            <span className="drawer-score-max">/ 100</span>
          </p>
          <p className="card-meta">
            {item.eligible
              ? 'Weighted percentile score across eligible municipalities'
              : 'Not scored: this municipality lacks population or companies data'}
          </p>
        </div>
        <div className="drawer-hero-tags">
          <StatusPill status={item.dataQualityFlag} />
          <span className="pill pill-neutral">
            <span className="pill-dot" aria-hidden="true" />
            {item.eligible ? 'Eligible' : 'Not scored'}
          </span>
        </div>
      </div>

      <section className="drawer-section" aria-label="Score components">
        <h3 className="drawer-section-title">Score components</h3>
        <ul className="component-list">
          {components.map((component) => (
            <li className="component-row" key={component.label}>
              <div className="component-head">
                <span className="component-name">
                  {component.label} <span className="weight-chip mono">{component.weight}</span>
                </span>
                <span className="component-value mono">{formatScore(component.value, 1)}</span>
              </div>
              <div className="progress" role="presentation">
                <span className="progress-fill progress-fill-mineral" style={{ width: `${Math.max(0, Math.min(100, component.value))}%` }} />
              </div>
              <p className="component-hint">{component.hint}</p>
            </li>
          ))}
        </ul>
        <p className="drawer-note">
          Opportunity score = 0.30 × population + 0.35 × business density + 0.20 × coverage gap + 0.15 × price dispersion.
          Percentile ranks are computed over eligible municipalities (population &gt; 0 and companies &gt; 0).
        </p>
      </section>

      <section className="drawer-section" aria-label="Territory metrics">
        <h3 className="drawer-section-title">Territory metrics</h3>
        <dl className="detail-grid">
          <div>
            <dt>Population</dt>
            <dd className="mono">{formatInteger(item.population)}</dd>
          </div>
          <div>
            <dt>Companies</dt>
            <dd className="mono">{formatInteger(item.companies)}</dd>
          </div>
          <div>
            <dt>Fuel stations</dt>
            <dd className="mono">{formatInteger(item.fuelStationCount)}</dd>
          </div>
          <div>
            <dt>Stations / 10k residents</dt>
            <dd className="mono">{formatDecimal(item.stationsPer10kPopulation, 2)}</dd>
          </div>
          <div>
            <dt>Avg diesel price</dt>
            <dd className="mono">{formatPrice(item.avgDieselPrice)}</dd>
          </div>
          <div>
            <dt>Avg petrol 95 price</dt>
            <dd className="mono">{formatPrice(item.avgPetrol95Price)}</dd>
          </div>
          <div>
            <dt>Min diesel price</dt>
            <dd className="mono">{formatPrice(item.minDieselPrice)}</dd>
          </div>
          <div>
            <dt>Max diesel price</dt>
            <dd className="mono">{formatPrice(item.maxDieselPrice)}</dd>
          </div>
          <div>
            <dt>Diesel price spread</dt>
            <dd className="mono">{item.dieselPriceSpread == null ? EMPTY_VALUE : `${formatPrice(item.dieselPriceSpread)}`}</dd>
          </div>
        </dl>
      </section>

      <section className="drawer-section" aria-label="Data quality">
        <h3 className="drawer-section-title">Data quality</h3>
        <div className="dq-row">
          <StatusPill status={item.dataQualityFlag} />
          <span className="dq-notes">{item.dataQualityNotes ?? 'No data-quality warnings for this municipality.'}</span>
        </div>
        <p className="drawer-note">Mart updated {formatDateTime(item.updatedAt)}. Values are derived from curated public snapshots; this is a demo dataset.</p>
      </section>
    </>
  );
}

export function TerritoriesPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const urlSearch = searchParams.get('search') ?? '';
  const urlDq = searchParams.get('dq') ?? '';
  const urlProvince = searchParams.get('province') ?? '';

  const [searchInput, setSearchInput] = useState(urlSearch);
  const [debouncedSearch, setDebouncedSearch] = useState(urlSearch.trim());
  const [province, setProvince] = useState(urlProvince);
  const [dq, setDq] = useState(urlDq);
  const [sort, setSort] = useState<SortKey>('opportunity');
  const [dir, setDir] = useState<SortDir>('desc');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(25);
  const [selected, setSelected] = useState<TerritoryItem | null>(null);

  // Keep in sync when navigating from another page with a new query string.
  useEffect(() => {
    if (urlSearch !== debouncedSearch) {
      setSearchInput(urlSearch);
      setDebouncedSearch(urlSearch.trim());
      setPage(0);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [urlSearch]);

  useEffect(() => {
    if (urlDq !== dq) {
      setDq(urlDq);
      setPage(0);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [urlDq]);

  useEffect(() => {
    if (urlProvince && urlProvince !== province) {
      setProvince(urlProvince);
      setPage(0);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [urlProvince]);

  // Debounce search input (~250ms) before querying.
  useEffect(() => {
    const timer = window.setTimeout(() => {
      const next = searchInput.trim();
      setDebouncedSearch((current) => (current === next ? current : next));
      setPage(0);
    }, 250);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  const provinces = useApiResource(() => api.provinces(), []);

  const query: TerritoryQuery = useMemo(
    () => ({ page, size, search: debouncedSearch, province, dq, sort, dir }),
    [page, size, debouncedSearch, province, dq, sort, dir],
  );
  const territories = useApiResource(
    () => api.territories(query),
    [query.page, query.size, query.search, query.province, query.dq, query.sort, query.dir],
  );

  const data = territories.data;
  const items = data?.items ?? [];
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / size));
  const from = total === 0 ? 0 : page * size + 1;
  const to = Math.min(total, (page + 1) * size);
  const hasFilters = Boolean(debouncedSearch || province || dq);

  const provinceOptions = useMemo(() => {
    const fromApi = provinces.data?.map((p) => p.province) ?? [];
    const set = new Set(fromApi);
    if (province) {
      set.add(province);
    }
    return Array.from(set).sort((a, b) => provinceName(a).localeCompare(provinceName(b)));
  }, [provinces.data, province]);

  const handleSort = (key: SortKey) => {
    if (key === sort) {
      setDir((current) => (current === 'asc' ? 'desc' : 'asc'));
    } else {
      setSort(key);
      setDir(DEFAULT_DIR[key]);
    }
    setPage(0);
  };

  const clearFilters = () => {
    setSearchInput('');
    setDebouncedSearch('');
    setProvince('');
    setDq('');
    setPage(0);
  };

  const exportCsv = () => {
    if (items.length === 0) {
      return;
    }
    downloadCsv(
      'territories.csv',
      ['municipality_code', 'municipality_name', 'province', 'population', 'companies', 'fuel_station_count', 'avg_diesel_price', 'avg_petrol95_price', 'opportunity_score', 'data_quality_flag'],
      items.map((item) => [
        item.municipalityCode,
        item.municipalityName,
        item.province,
        item.population,
        item.companies,
        item.fuelStationCount,
        item.avgDieselPrice,
        item.avgPetrol95Price,
        item.opportunityScore,
        item.dataQualityFlag,
      ]),
    );
  };

  return (
    <div className="page">
      <PageHeader
        eyebrow="EXPLORE / TERRITORIES"
        title="Territories"
        description="Search, filter and inspect every municipality in the opportunity mart — score components, coverage and fuel-price metrics."
        actions={
          <button type="button" className="btn btn-secondary" onClick={territories.reload} disabled={territories.loading}>
            <RefreshIcon size={16} />
            Refresh
          </button>
        }
      />

      <section className="card table-card" aria-label="Territories table">
        <div className="table-toolbar">
          <div className="toolbar-left">
            <div className="search-field">
              <span className="search-icon" aria-hidden="true">
                <SearchIcon size={16} />
              </span>
              <label className="sr-only" htmlFor="territory-search">
                Search municipalities
              </label>
              <input
                id="territory-search"
                type="search"
                value={searchInput}
                onChange={(event) => setSearchInput(event.target.value)}
                placeholder="Search municipality or code…"
                autoComplete="off"
              />
              {searchInput ? (
                <button
                  type="button"
                  className="search-clear"
                  aria-label="Clear search"
                  onClick={() => {
                    setSearchInput('');
                    setDebouncedSearch('');
                    setPage(0);
                  }}
                >
                  <XIcon size={14} />
                </button>
              ) : null}
            </div>
            <div className="select-field">
              <label className="sr-only" htmlFor="province-filter">
                Filter by province
              </label>
              <select
                id="province-filter"
                className="select"
                value={province}
                onChange={(event) => {
                  setProvince(event.target.value);
                  setPage(0);
                }}
              >
                <option value="">All provinces</option>
                {provinceOptions.map((option) => (
                  <option key={option} value={option}>
                    {option}
                  </option>
                ))}
              </select>
            </div>
          </div>
          <div className="toolbar-right">
            <span className="result-count" aria-live="polite">
              {formatInteger(total)} {hasFilters ? 'matching ' : ''}municipalit{total === 1 ? 'y' : 'ies'}
            </span>
            <button type="button" className="btn btn-secondary" onClick={exportCsv} disabled={items.length === 0}>
              <DownloadIcon size={16} />
              Export CSV
            </button>
          </div>
        </div>

        {hasFilters ? (
          <div className="filter-chips" aria-label="Active filters">
            {debouncedSearch ? (
              <span className="filter-chip">
                Search: <strong>{debouncedSearch}</strong>
                <button
                  type="button"
                  aria-label={`Remove search filter ${debouncedSearch}`}
                  onClick={() => {
                    setSearchInput('');
                    setDebouncedSearch('');
                    setPage(0);
                  }}
                >
                  <XIcon size={13} />
                </button>
              </span>
            ) : null}
            {province ? (
              <span className="filter-chip">
                Province: <strong>{province}</strong>
                <button
                  type="button"
                  aria-label={`Remove province filter ${province}`}
                  onClick={() => {
                    setProvince('');
                    setPage(0);
                  }}
                >
                  <XIcon size={13} />
                </button>
              </span>
            ) : null}
            {dq ? (
              <span className="filter-chip">
                Data quality: <strong>{dq === 'WARN' ? 'Warning' : 'Pass'}</strong>
                <button
                  type="button"
                  aria-label="Remove data quality filter"
                  onClick={() => {
                    setDq('');
                    setPage(0);
                  }}
                >
                  <XIcon size={13} />
                </button>
              </span>
            ) : null}
            <button type="button" className="btn btn-ghost btn-inline" onClick={clearFilters}>
              Clear all
            </button>
          </div>
        ) : null}

        {territories.error && !data ? (
          <div className="table-state-pad">
            <ErrorBanner message={territories.error} onRetry={territories.reload} />
          </div>
        ) : null}

        {territories.error && data ? (
          <div className="table-state-pad">
            <ErrorBanner title="Showing last loaded rows" message={territories.error} onRetry={territories.reload} />
          </div>
        ) : null}

        {!data && territories.loading ? <TableSkeleton rows={7} label="Loading territories" /> : null}

        {data && total === 0 && hasFilters ? (
          <EmptyState
            icon={<SearchIcon size={22} />}
            title="No results match these filters"
            description="Try a different municipality name, code, province or clear the active filters."
            action={
              <button type="button" className="btn btn-secondary" onClick={clearFilters}>
                Clear filters
              </button>
            }
          />
        ) : null}

        {data && total === 0 && !hasFilters ? (
          <EmptyState
            icon={<TerritoryIcon size={22} />}
            title="No territory data yet"
            description="Run the pipeline from the overview to ingest public sources and build the opportunity mart."
            action={
              <button type="button" className="btn btn-primary" onClick={() => navigate('/')}>
                Go to overview
              </button>
            }
          />
        ) : null}

        {data && total > 0 ? (
          <>
            <div className={`table-scroll${territories.loading ? ' is-refreshing' : ''}`} aria-busy={territories.loading}>
              <table className="data-table territories-table">
                <thead>
                  <tr>
                    <th scope="col">Code</th>
                    <SortHeader label="Municipality" sortKey="name" activeSort={sort} activeDir={dir} onSort={handleSort} />
                    <th scope="col">Province</th>
                    <SortHeader label="Population" sortKey="population" activeSort={sort} activeDir={dir} onSort={handleSort} numeric />
                    <SortHeader label="Companies" sortKey="companies" activeSort={sort} activeDir={dir} onSort={handleSort} numeric />
                    <SortHeader label="Stations" sortKey="stations" activeSort={sort} activeDir={dir} onSort={handleSort} numeric />
                    <SortHeader label="Avg diesel" sortKey="diesel" activeSort={sort} activeDir={dir} onSort={handleSort} numeric />
                    <SortHeader label="Opportunity" sortKey="opportunity" activeSort={sort} activeDir={dir} onSort={handleSort} numeric />
                    <th scope="col">Quality</th>
                    <th scope="col" aria-label="Open details" />
                  </tr>
                </thead>
                <tbody>
                  {items.map((item) => (
                    <tr key={item.municipalityCode} className="clickable-row" onClick={() => setSelected(item)}>
                      <td className="mono">{item.municipalityCode}</td>
                      <td>
                        <span className="cell-strong">{item.municipalityName}</span>
                        {item.dataQualityNotes ? <span className="cell-sub">{item.dataQualityNotes}</span> : null}
                      </td>
                      <td>{provinceName(item.province)}</td>
                      <td className="num mono">{formatInteger(item.population)}</td>
                      <td className="num mono">{formatInteger(item.companies)}</td>
                      <td className="num mono">{formatInteger(item.fuelStationCount)}</td>
                      <td className="num mono">{formatPrice(item.avgDieselPrice)}</td>
                      <td className="num">
                        <span className="score-cell">
                          <span className={`score-pill score-${scoreTone(item.opportunityScore)}`}>{formatScore(item.opportunityScore, 1)}</span>
                          <span className="score-bar" aria-hidden="true">
                            <span className={`score-bar-fill score-bar-${scoreTone(item.opportunityScore)}`} style={{ width: `${Math.max(0, Math.min(100, item.opportunityScore))}%` }} />
                          </span>
                        </span>
                      </td>
                      <td>
                        <StatusPill status={item.dataQualityFlag} />
                      </td>
                      <td className="cell-action">
                        <button
                          type="button"
                          className="row-action"
                          aria-label={`View details for ${item.municipalityName}`}
                          onClick={(event) => {
                            event.stopPropagation();
                            setSelected(item);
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

            <div className="table-footer">
              <p className="pagination-summary">
                Showing <span className="mono">{formatInteger(from)}–{formatInteger(to)}</span> of <span className="mono">{formatInteger(total)}</span>
              </p>
              <div className="pagination-controls">
                <label className="page-size">
                  <span className="sr-only">Rows per page</span>
                  <select
                    className="select select-sm"
                    value={size}
                    onChange={(event) => {
                      setSize(Number(event.target.value));
                      setPage(0);
                    }}
                    aria-label="Rows per page"
                  >
                    {PAGE_SIZES.map((option) => (
                      <option key={option} value={option}>
                        {option} / page
                      </option>
                    ))}
                  </select>
                </label>
                <nav className="pagination" aria-label="Pagination">
                  <button
                    type="button"
                    className="page-btn"
                    onClick={() => setPage((current) => Math.max(0, current - 1))}
                    disabled={page === 0}
                  >
                    Prev
                  </button>
                  {pageItems(page, totalPages).map((entry, index) =>
                    entry === 'ellipsis' ? (
                      <span className="page-ellipsis" key={`ellipsis-${index}`} aria-hidden="true">
                        …
                      </span>
                    ) : (
                      <button
                        key={entry}
                        type="button"
                        className={`page-btn${entry === page ? ' active' : ''}`}
                        aria-label={`Go to page ${entry + 1}`}
                        aria-current={entry === page ? 'page' : undefined}
                        onClick={() => setPage(entry)}
                      >
                        {entry + 1}
                      </button>
                    ),
                  )}
                  <button
                    type="button"
                    className="page-btn"
                    onClick={() => setPage((current) => Math.min(totalPages - 1, current + 1))}
                    disabled={page >= totalPages - 1}
                  >
                    Next
                  </button>
                </nav>
              </div>
            </div>
          </>
        ) : null}
      </section>

      {selected ? (
        <Drawer
          open
          onClose={() => setSelected(null)}
          title={selected.municipalityName}
          subtitle={
            <>
              <span className="mono">{selected.municipalityCode}</span> · {selected.province}
            </>
          }
          footer={<span className="card-meta">Territory profile · demo dataset from INE and MITECO</span>}
        >
          <TerritoryDrawerContent item={selected} />
        </Drawer>
      ) : null}

      {!territories.data && !territories.loading && !territories.error ? (
        <EmptyState icon={<DatabaseIcon size={22} />} title="Nothing loaded" description="Refresh to query the territory mart." />
      ) : null}
    </div>
  );
}
