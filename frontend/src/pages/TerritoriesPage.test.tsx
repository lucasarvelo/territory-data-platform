import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { renderWithProviders } from '../test/render';
import { sampleProvinceSummaries, sampleTerritories } from '../test/fixtures';
import type { TerritoryItem, TerritoriesResponse } from '../lib/types';

vi.mock('../lib/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../lib/api')>();
  return {
    ...actual,
    api: {
      overview: vi.fn(),
      territories: vi.fn(),
      provinces: vi.fn(),
      runs: vi.fn(),
      run: vi.fn(),
      quality: vi.fn(),
      sources: vi.fn(),
      triggerRefresh: vi.fn(),
    },
  };
});

import { TerritoriesPage } from './TerritoriesPage';
import { api, type TerritoryQuery } from '../lib/api';

const mocked = vi.mocked(api);

function paragraphWithText(text: string) {
  return (_content: string, element: Element | null) =>
    element?.tagName === 'P' && (element.textContent ?? '').replace(/\s+/g, ' ').trim() === text;
}

function server(items: TerritoryItem[]) {
  return async (query: TerritoryQuery): Promise<TerritoriesResponse> => {
    const search = (query.search ?? '').trim().toLowerCase();
    const filtered = items.filter((item) => {
      if (search && !item.municipalityName.toLowerCase().includes(search) && !item.municipalityCode.includes(search)) {
        return false;
      }
      if (query.province && item.province !== query.province && item.provinceCode !== query.province) {
        return false;
      }
      if (query.dq && item.dataQualityFlag !== query.dq) {
        return false;
      }
      return true;
    });
    const sortValue = (item: TerritoryItem): string | number | null => {
      switch (query.sort) {
        case 'population':
          return item.population;
        case 'companies':
          return item.companies;
        case 'stations':
          return item.fuelStationCount;
        case 'diesel':
          return item.avgDieselPrice;
        case 'name':
          return item.municipalityName;
        default:
          return item.opportunityScore;
      }
    };
    const dir = query.dir === 'asc' ? 1 : -1;
    const sorted = [...filtered].sort((a, b) => {
      const av = sortValue(a);
      const bv = sortValue(b);
      if (av == null && bv == null) {
        return a.municipalityCode.localeCompare(b.municipalityCode);
      }
      if (av == null) {
        return 1;
      }
      if (bv == null) {
        return -1;
      }
      if (typeof av === 'string' && typeof bv === 'string') {
        return av.localeCompare(bv) * dir || a.municipalityCode.localeCompare(b.municipalityCode);
      }
      return ((av as number) - (bv as number)) * dir || a.municipalityCode.localeCompare(b.municipalityCode);
    });
    const start = query.page * query.size;
    return {
      items: sorted.slice(start, start + query.size),
      total: sorted.length,
      page: query.page,
      size: query.size,
    };
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  mocked.territories.mockReset();
  mocked.provinces.mockReset();
  mocked.territories.mockImplementation(server(sampleTerritories));
  mocked.provinces.mockResolvedValue(sampleProvinceSummaries);
});

describe('TerritoriesPage', () => {
  it('renders the territory table with pagination summary and result count', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    expect(await within(table).findByText('28079')).toBeInTheDocument();
    expect(screen.getByText('12 municipalities')).toBeInTheDocument();
    expect(screen.getByText(/Showing/)).toHaveTextContent('Showing 1–12 of 12');
    expect(within(table).getAllByRole('row')).toHaveLength(13);
    expect(within(table).getByRole('button', { name: 'View details for Madrid' })).toBeInTheDocument();
    // score pill and DQ pill carry text labels, never colour alone
    expect(within(table).getAllByText('Warning').length).toBeGreaterThan(0);
    expect(within(table).getByText('85.0')).toBeInTheDocument();
    expect(mocked.territories).toHaveBeenCalledWith(
      expect.objectContaining({ page: 0, size: 25, sort: 'opportunity', dir: 'desc' }),
    );
  });

  it('debounces search, updates the result count and clears the active filter chip', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    await within(table).findByText('28079');

    const searchInput = screen.getByRole('searchbox', { name: 'Search municipalities' });
    fireEvent.change(searchInput, { target: { value: 'alb' } });

    await waitFor(() => expect(screen.getByText('1 matching municipality')).toBeInTheDocument(), { timeout: 2000 });
    expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ search: 'alb', page: 0 }));
    expect(within(table).getByText('02003')).toBeInTheDocument();
    expect(within(table).queryByText('28079')).not.toBeInTheDocument();
    expect(screen.getByText('Albacete', { selector: '.cell-strong' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Remove search filter alb' }));
    await waitFor(() => expect(within(table).getByText('28079')).toBeInTheDocument(), { timeout: 2000 });
    expect(screen.getByText('12 municipalities')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Remove search filter alb' })).not.toBeInTheDocument();
  });

  it('filters by province from the select', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    await within(table).findByText('28079');

    fireEvent.change(screen.getByRole('combobox', { name: 'Filter by province' }), { target: { value: '02 Albacete' } });

    await waitFor(() => expect(screen.getByText('8 matching municipalities')).toBeInTheDocument());
    expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ province: '02 Albacete', page: 0 }));
    expect(within(table).getByText('02003')).toBeInTheDocument();
    expect(within(table).queryByText('28079')).not.toBeInTheDocument();

    // remove province filter via chip
    fireEvent.click(screen.getByRole('button', { name: 'Remove province filter 02 Albacete' }));
    await waitFor(() => expect(screen.getByText('12 municipalities')).toBeInTheDocument());
  });

  it('sorts by column and toggles aria-sort', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    await within(table).findByText('28079');

    const populationButton = within(table).getByRole('button', { name: 'Population' });
    fireEvent.click(populationButton);
    await waitFor(() =>
      expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ sort: 'population', dir: 'desc' })),
    );
    await waitFor(() =>
      expect(within(table).getByRole('columnheader', { name: /population/i })).toHaveAttribute('aria-sort', 'descending'),
    );

    fireEvent.click(populationButton);
    await waitFor(() =>
      expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ sort: 'population', dir: 'asc' })),
    );
    await waitFor(() => {
      const rows = within(table).getAllByRole('row');
      expect(rows[1].textContent).toContain('Town 1');
    });
    expect(within(table).getByRole('columnheader', { name: /population/i })).toHaveAttribute('aria-sort', 'ascending');
  });

  it('paginates, changes page size and keeps the current page accessible', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    await within(table).findByText('28079');

    fireEvent.change(screen.getByRole('combobox', { name: 'Rows per page' }), { target: { value: '10' } });
    await waitFor(() => expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ page: 0, size: 10 })));
    expect(await screen.findByText(paragraphWithText('Showing 1–10 of 12'))).toBeInTheDocument();
    expect(within(table).getAllByRole('row')).toHaveLength(11);

    fireEvent.click(screen.getByRole('button', { name: 'Next' }));
    await waitFor(() => expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ page: 1, size: 10 })));
    expect(await screen.findByText(paragraphWithText('Showing 11–12 of 12'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Go to page 2' })).toHaveAttribute('aria-current', 'page');
    expect(within(table).getAllByRole('row')).toHaveLength(3);
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
  });

  it('opens the territory drawer with score components and closes on Escape', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    await within(table).findByText('28079');

    fireEvent.click(within(table).getByRole('button', { name: 'View details for Madrid' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('heading', { name: 'Madrid' })).toBeInTheDocument();
    expect(within(dialog).getByText('Score components')).toBeInTheDocument();
    expect(within(dialog).getByText('85.0')).toBeInTheDocument();
    expect(within(dialog).getByText(/Coverage gap/)).toBeInTheDocument();
    expect(within(dialog).getByText('30%')).toBeInTheDocument();
    expect(within(dialog).getByText('35%')).toBeInTheDocument();
    expect(within(dialog).getAllByText('1,690 €/L').length).toBeGreaterThan(0);
    expect(within(dialog).getByText('3,400,000')).toBeInTheDocument();
    expect(within(dialog).getByText('No data-quality warnings for this municipality.')).toBeInTheDocument();

    fireEvent.keyDown(document, { key: 'Escape' });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('shows the filter empty state and clears filters', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const table = await screen.findByRole('table');
    await within(table).findByText('28079');

    fireEvent.change(screen.getByRole('searchbox', { name: 'Search municipalities' }), { target: { value: 'zzzz' } });
    expect(await screen.findByText('No results match these filters', undefined, { timeout: 2000 })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Clear filters' }));
    const reloadedTable = await screen.findByRole('table');
    expect(await within(reloadedTable).findByText('28079')).toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'Search municipalities' })).toHaveValue('');
  });

  it('supports the dq URL filter and shows an error state with retry', async () => {
    mocked.territories.mockReset();
    mocked.territories
      .mockRejectedValueOnce(new Error('Territories API offline'))
      .mockImplementation(server(sampleTerritories));

    renderWithProviders(<TerritoriesPage />, { route: '/territories' });
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Territories API offline');

    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    const table = await screen.findByRole('table');
    expect(await within(table).findByText('28079')).toBeInTheDocument();
    expect(mocked.territories).toHaveBeenCalledTimes(2);
  });

  it('applies the dq query parameter from the URL (Data Quality deep link)', async () => {
    renderWithProviders(<TerritoriesPage />, { route: '/territories?dq=WARN' });
    const table = await screen.findByRole('table');
    expect(await within(table).findByText('02009')).toBeInTheDocument();
    expect(mocked.territories).toHaveBeenLastCalledWith(expect.objectContaining({ dq: 'WARN' }));
    // 6 warning-flagged rows in the fixture set (Almansa + 5 towns), plus header
    expect(within(table).getAllByRole('row')).toHaveLength(7);
    expect(screen.getByRole('button', { name: 'Remove data quality filter' })).toBeInTheDocument();
  });
});
