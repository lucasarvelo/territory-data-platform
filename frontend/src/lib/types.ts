export type RunStatus = 'RUNNING' | 'SUCCESS' | 'WARN' | 'FAILED';
export type QualityStatus = 'PASS' | 'WARN' | 'FAIL';

export interface Totals {
  municipalities: number;
  population: number;
  companies: number;
  fuelStations: number;
  matchedFuelStations: number;
  avgDieselPrice: number | null;
  avgPetrol95Price: number | null;
  municipalitiesWithWarnings: number;
}

export interface QualitySummary {
  total: number;
  pass: number;
  warn: number;
  fail: number;
  passRate: number;
}

export interface LastRefresh {
  runId: number | null;
  jobName: string;
  status: RunStatus;
  trigger: string;
  startedAt: string | null;
  finishedAt: string | null;
  durationMs: number | null;
  message: string | null;
}

export interface TopMunicipality {
  municipalityCode: string;
  municipalityName: string;
  province: string;
  population: number;
  companies: number;
  fuelStationCount: number;
  avgDieselPrice: number | null;
  opportunityScore: number;
}

export interface ProvinceHighlight {
  province: string;
  provinceCode: string;
  municipalityCount: number;
  population: number;
  companies: number;
  fuelStationCount: number;
  avgDieselPrice: number | null;
  avgPetrol95Price: number | null;
  avgOpportunityScore: number;
  topMunicipality: string | null;
}

export interface SourceStatus {
  key: string;
  name: string;
  dataset: string;
  latestMode: string;
  fetchedAt: string | null;
  rowCount: number | null;
  skippedCount: number | null;
  latestYear: number | null;
  sourceUrl: string;
}

export interface Overview {
  totals: Totals;
  quality: QualitySummary;
  lastRefresh: LastRefresh | null;
  topMunicipalities: TopMunicipality[];
  provinceHighlights: ProvinceHighlight[];
  sources: SourceStatus[];
  refreshInProgress: boolean;
}

export interface TerritoryItem {
  municipalityCode: string;
  municipalityName: string;
  province: string;
  provinceCode: string;
  population: number;
  companies: number;
  fuelStationCount: number;
  avgDieselPrice: number | null;
  avgPetrol95Price: number | null;
  minDieselPrice: number | null;
  maxDieselPrice: number | null;
  dieselPriceSpread: number | null;
  stationsPer10kPopulation: number;
  populationScore: number;
  businessScore: number;
  coverageScore: number;
  pricingScore: number;
  opportunityScore: number;
  eligible: boolean;
  dataQualityFlag: 'PASS' | 'WARN';
  dataQualityNotes: string | null;
  updatedAt: string | null;
}

export interface TerritoriesResponse {
  items: TerritoryItem[];
  total: number;
  page: number;
  size: number;
}

export interface ProvinceSummary {
  province: string;
  provinceCode: string;
  municipalityCount: number;
  population: number;
  companies: number;
  fuelStationCount: number;
  avgDieselPrice: number | null;
  avgPetrol95Price: number | null;
  avgOpportunityScore: number;
  topMunicipality: string | null;
  topMunicipalityCode: string | null;
  topOpportunityScore: number | null;
  updatedAt: string | null;
}

export interface RunSummary {
  id: number;
  jobName: string;
  trigger: string;
  status: RunStatus;
  startedAt: string;
  finishedAt: string | null;
  durationMs: number | null;
  readCount: number;
  writeCount: number;
  skippedCount: number;
  message: string | null;
  jobExecutionId: number | null;
}

export interface RunsResponse {
  items: RunSummary[];
}

export interface RunStep {
  stepName: string;
  status: string;
  readCount: number;
  writeCount: number;
  skippedCount: number;
  durationMs: number | null;
  startedAt: string | null;
  finishedAt: string | null;
  exitMessage: string | null;
}

export interface RunDetail {
  run: RunSummary;
  steps: RunStep[];
  logLines: string[];
}

export interface QualityCheck {
  id: number;
  checkName: string;
  dimension: string;
  status: QualityStatus;
  affectedCount: number;
  totalCount: number;
  passRate: number;
  threshold: string | null;
  detail: string | null;
  checkedAt: string | null;
  runId: number | null;
}

export interface QualityResponse {
  run: RunSummary | null;
  summary: QualitySummary;
  checks: QualityCheck[];
  checkedAt: string | null;
  runId: number | null;
}

export interface SnapshotInfo {
  id: number;
  mode: string;
  fetchedAt: string | null;
  sourceUrl: string | null;
  rowCount: number;
  skippedCount: number;
  status: string;
  createdAt: string | null;
}

export interface SourceDetail {
  key: string;
  name: string;
  dataset: string;
  description: string;
  sourceUrl: string;
  liveUrl: string;
  license: string;
  attribution: string;
  snapshotFile: string;
  manifestYear: number | null;
  manifestRowCount: number | null;
  manifestRawRowCount: number | null;
  manifestCandidateRowCount: number | null;
  filter: string | null;
  manifestFetchedAt: string | null;
  latestSnapshot: SnapshotInfo | null;
}

export interface SourcesResponse {
  mode: string;
  snapshotGeneratedAt: string | null;
  snapshotNote: string | null;
  sources: SourceDetail[];
}

export interface RefreshResponse {
  accepted: boolean;
  trigger: string;
  message: string;
}
