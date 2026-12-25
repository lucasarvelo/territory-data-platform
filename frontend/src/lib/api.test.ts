import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, ApiRequestError, buildTerritoryQuery } from './api';

describe('buildTerritoryQuery', () => {
  it('serializes page, size, sort, dir and optional filters', () => {
    expect(buildTerritoryQuery({ page: 0, size: 25, sort: 'opportunity', dir: 'desc' })).toBe(
      'page=0&size=25&sort=opportunity&dir=desc',
    );
    expect(
      buildTerritoryQuery({
        page: 2,
        size: 50,
        search: '  Madrid ',
        province: '28 Madrid',
        dq: 'WARN',
        sort: 'population',
        dir: 'asc',
      }),
    ).toBe('page=2&size=50&sort=population&dir=asc&search=Madrid&province=28+Madrid&dq=WARN');
  });

  it('omits blank optional filters', () => {
    expect(buildTerritoryQuery({ page: 0, size: 10, search: '   ', province: '', dq: '', sort: 'name', dir: 'asc' })).toBe(
      'page=0&size=10&sort=name&dir=asc',
    );
  });
});

describe('api client', () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function jsonResponse(body: unknown, status = 200): Response {
    return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
  }

  it('calls the overview endpoint and parses JSON', async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse({ ok: true }));
    await expect(api.overview()).resolves.toEqual({ ok: true });
    expect(fetchMock).toHaveBeenCalledWith('/api/overview', expect.objectContaining({ headers: expect.objectContaining({ Accept: 'application/json' }) }));
  });

  it('builds the territories URL from the query object', async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse({ items: [], total: 0, page: 1, size: 10 }));
    await api.territories({ page: 1, size: 10, search: 'alb', province: '02 Albacete', sort: 'name', dir: 'asc' });
    expect(fetchMock.mock.calls[0][0]).toBe(
      '/api/territories?page=1&size=10&sort=name&dir=asc&search=alb&province=02+Albacete',
    );
  });

  it('throws an ApiRequestError with the server error code and message', async () => {
    fetchMock.mockResolvedValueOnce(jsonResponse({ error: 'refresh_in_progress', message: 'A refresh is already running' }, 409));
    const error = await api.triggerRefresh().catch((err: unknown) => err);
    expect(error).toBeInstanceOf(ApiRequestError);
    expect((error as ApiRequestError).status).toBe(409);
    expect((error as ApiRequestError).code).toBe('refresh_in_progress');
    expect((error as ApiRequestError).message).toBe('A refresh is already running');
    expect(fetchMock).toHaveBeenCalledWith('/api/pipeline/refresh', expect.objectContaining({ method: 'POST' }));
  });

  it('wraps network failures in a friendly ApiRequestError', async () => {
    fetchMock.mockRejectedValueOnce(new TypeError('Failed to fetch'));
    const error = await api.quality().catch((err: unknown) => err);
    expect(error).toBeInstanceOf(ApiRequestError);
    expect((error as ApiRequestError).status).toBe(0);
    expect((error as ApiRequestError).code).toBe('network_error');
    expect((error as ApiRequestError).message).toContain('Cannot reach the Territory Data Platform API');
  });

  it('falls back to a generic message when the error body is missing', async () => {
    fetchMock.mockResolvedValueOnce(new Response('not json', { status: 500 }));
    const error = await api.provinces().catch((err: unknown) => err);
    expect(error).toBeInstanceOf(ApiRequestError);
    expect((error as ApiRequestError).code).toBe('request_failed');
    expect((error as ApiRequestError).message).toBe('Request failed with status 500');
  });
});
