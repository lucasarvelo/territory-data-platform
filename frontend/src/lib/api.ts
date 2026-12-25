import type {
  Overview,
  ProvinceSummary,
  QualityResponse,
  RefreshResponse,
  RunDetail,
  RunsResponse,
  SourcesResponse,
  TerritoriesResponse,
} from './types';

export class ApiRequestError extends Error {
  status: number;
  code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = 'ApiRequestError';
    this.status = status;
    this.code = code;
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, {
      ...init,
      headers: {
        Accept: 'application/json',
        ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
        ...(init?.headers ?? {}),
      },
    });
  } catch {
    throw new ApiRequestError(
      0,
      'network_error',
      'Cannot reach the Territory Data Platform API. Check that the backend is running and try again.',
    );
  }

  let payload: unknown = null;
  try {
    payload = await response.json();
  } catch {
    payload = null;
  }

  if (!response.ok) {
    const error = payload as { error?: string; message?: string } | null;
    throw new ApiRequestError(
      response.status,
      error?.error ?? 'request_failed',
      error?.message ?? `Request failed with status ${response.status}`,
    );
  }
  return payload as T;
}

export interface TerritoryQuery {
  page: number;
  size: number;
  search?: string;
  province?: string;
  dq?: string;
  sort: string;
  dir: 'asc' | 'desc';
}

export function buildTerritoryQuery(query: TerritoryQuery): string {
  const params = new URLSearchParams();
  params.set('page', String(query.page));
  params.set('size', String(query.size));
  params.set('sort', query.sort);
  params.set('dir', query.dir);
  if (query.search && query.search.trim()) {
    params.set('search', query.search.trim());
  }
  if (query.province && query.province.trim()) {
    params.set('province', query.province.trim());
  }
  if (query.dq && query.dq.trim()) {
    params.set('dq', query.dq.trim());
  }
  return params.toString();
}

export const api = {
  overview: () => request<Overview>('/api/overview'),
  territories: (query: TerritoryQuery) =>
    request<TerritoriesResponse>(`/api/territories?${buildTerritoryQuery(query)}`),
  provinces: () => request<ProvinceSummary[]>('/api/provinces'),
  runs: (limit = 50) => request<RunsResponse>(`/api/runs?limit=${limit}`),
  run: (id: number) => request<RunDetail>(`/api/runs/${id}`),
  quality: () => request<QualityResponse>('/api/quality'),
  sources: () => request<SourcesResponse>('/api/sources'),
  triggerRefresh: () => request<RefreshResponse>('/api/pipeline/refresh', { method: 'POST' }),
};
