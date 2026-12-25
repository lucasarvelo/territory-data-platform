import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { renderWithProviders } from '../test/render';
import { sampleProvinceSummaries } from '../test/fixtures';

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

import { ProvincesPage } from './ProvincesPage';
import { api } from '../lib/api';

const mocked = vi.mocked(api);

beforeEach(() => {
  vi.clearAllMocks();
  mocked.provinces.mockReset();
  mocked.provinces.mockResolvedValue(sampleProvinceSummaries);
});

describe('ProvincesPage', () => {
  it('renders province comparisons, insights and table rows', async () => {
    renderWithProviders(<ProvincesPage />);
    expect(screen.getByRole('heading', { level: 1, name: 'Provinces' })).toBeInTheDocument();

    const table = await screen.findByRole('table');
    expect((await within(table).findAllByText('Albacete')).length).toBeGreaterThan(0);
    expect(within(table).getByText('1,540 €/L')).toBeInTheDocument();
    expect(within(table).getByText('33.3')).toBeInTheDocument();
    expect(within(table).getAllByRole('row')).toHaveLength(4);

    // insight cards
    expect(screen.getByText('HIGHEST OPPORTUNITY')).toBeInTheDocument();
    expect(screen.getAllByText('Barcelona').length).toBeGreaterThan(0);
    expect(screen.getByText('Province summaries in the mart')).toBeInTheDocument();
    expect(screen.getByText('3 provinces', { selector: '.result-count' })).toBeInTheDocument();
  });

  it('filters the table by search and shows the filter empty state', async () => {
    renderWithProviders(<ProvincesPage />);
    const table = await screen.findByRole('table');
    expect((await within(table).findAllByText('Albacete')).length).toBeGreaterThan(0);

    const search = screen.getByRole('searchbox', { name: 'Search provinces' });
    fireEvent.change(search, { target: { value: 'alb' } });
    await waitFor(() => expect(within(table).getAllByRole('row')).toHaveLength(2));
    expect(within(table).getAllByText('Albacete').length).toBeGreaterThan(0);
    expect(within(table).queryByText('Madrid')).not.toBeInTheDocument();

    fireEvent.change(search, { target: { value: 'zzzz' } });
    expect(await screen.findByText('No results match these filters')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Clear search' }));
    await waitFor(() => expect(screen.getByRole('searchbox', { name: 'Search provinces' })).toHaveValue(''));
    const restoredTable = await screen.findByRole('table');
    expect(within(restoredTable).getAllByText('Madrid').length).toBeGreaterThan(0);
  });

  it('switches between fuel price and opportunity charts and exposes a table view', async () => {
    renderWithProviders(<ProvincesPage />);
    await screen.findByRole('table');

    expect(screen.getByText(/Average diesel and petrol 95 prices/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Opportunity score' }));
    expect(screen.getByText(/Average opportunity score \(0–100\)/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'View as table' }));
    expect(screen.getByRole('button', { name: 'View as chart' })).toBeInTheDocument();
    expect(screen.getAllByRole('table')).toHaveLength(2);
    fireEvent.click(screen.getByRole('button', { name: 'View as chart' }));
    expect(screen.getByRole('button', { name: 'View as table' })).toBeInTheDocument();
  });

  it('shows an empty state when there are no provinces', async () => {
    mocked.provinces.mockResolvedValue([]);
    renderWithProviders(<ProvincesPage />);
    expect(await screen.findByText('No province data yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Go to overview' })).toBeInTheDocument();
  });

  it('shows an error state and retries', async () => {
    mocked.provinces.mockReset();
    mocked.provinces.mockRejectedValueOnce(new Error('Provinces API offline')).mockResolvedValue(sampleProvinceSummaries);
    renderWithProviders(<ProvincesPage />);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Provinces API offline');
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    const table = await screen.findByRole('table');
    expect((await within(table).findAllByText('Albacete')).length).toBeGreaterThan(0);
    expect(mocked.provinces).toHaveBeenCalledTimes(2);
  });
});
