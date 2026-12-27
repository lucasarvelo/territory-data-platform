import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { renderWithProviders } from '../test/render';
import { sampleOverview } from '../test/fixtures';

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

import { OverviewPage } from './OverviewPage';
import { ApiRequestError, api } from '../lib/api';

const mocked = vi.mocked(api);

beforeEach(() => {
  vi.clearAllMocks();
  mocked.overview.mockReset();
  mocked.triggerRefresh.mockReset();
  mocked.overview.mockResolvedValue(sampleOverview);
  mocked.triggerRefresh.mockResolvedValue({ accepted: true, trigger: 'MANUAL', message: 'Pipeline refresh started' });
});

describe('OverviewPage', () => {
  it('renders KPI cards, sources, quality donut, top municipalities and latest run', async () => {
    renderWithProviders(<OverviewPage />);

    expect(screen.getByRole('heading', { level: 1, name: 'Territory opportunity overview' })).toBeInTheDocument();
    expect(await screen.findByText('8,132', { selector: '.kpi-value' })).toBeInTheDocument();
    expect(screen.getByText('49.6M')).toBeInTheDocument();
    expect(screen.getByText('3.3M')).toBeInTheDocument();
    expect(screen.getByText('11,553', { selector: '.kpi-value' })).toBeInTheDocument();
    expect(screen.getByText('1.603 €/L')).toBeInTheDocument();
    expect(screen.getByText('Avg petrol 95: 1.436 €/L')).toBeInTheDocument();
    expect(screen.getByText('1,221')).toBeInTheDocument();

    // source status strip
    expect(screen.getByText('INE population by municipality')).toBeInTheDocument();
    expect(screen.getByText('INE companies by municipality')).toBeInTheDocument();
    expect(screen.getByText('MITECO fuel station prices')).toBeInTheDocument();
    expect(screen.getByText(/INE tables 29005 & 4721 \(CC BY 4.0\)/)).toBeInTheDocument();

    // quality donut with labelled counts
    expect(screen.getByText('75.0%')).toBeInTheDocument();
    expect(screen.getByText('checks passing')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Open Data Quality/i })).toHaveAttribute('href', '/data-quality');

    // top opportunities table
    expect(screen.getByText('València')).toBeInTheDocument();
    expect(screen.getByText('89.2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Open València in Territories' })).toBeInTheDocument();

    // recent run
    expect(screen.getByText(/Marts rebuilt; DQ checks: 9 pass, 3 warn, 0 fail/)).toBeInTheDocument();
    expect(screen.getByText('#RUN-0004')).toBeInTheDocument();

    // chart can be switched to an accessible table
    fireEvent.click(screen.getByRole('button', { name: 'View as table' }));
    expect(screen.getByRole('button', { name: 'View as chart' })).toBeInTheDocument();
    const provinceCard = screen.getByRole('region', { name: 'Province opportunity' });
    expect(within(provinceCard).getByText('Valencia/València')).toBeInTheDocument();
  });

  it('shows an error state with retry when the API is offline', async () => {
    mocked.overview.mockReset();
    mocked.overview
      .mockRejectedValueOnce(new Error('Cannot reach the Territory Data Platform API. Check that the backend is running and try again.'))
      .mockResolvedValue(sampleOverview);

    renderWithProviders(<OverviewPage />);
    expect(await screen.findByRole('alert')).toHaveTextContent('Cannot reach the Territory Data Platform API.');
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    expect(await screen.findByText('8,132', { selector: '.kpi-value' })).toBeInTheDocument();
    expect(mocked.overview).toHaveBeenCalledTimes(2);
  });

  it('disables the Run pipeline button while a refresh request is in flight', async () => {
    mocked.triggerRefresh.mockReset();
    mocked.triggerRefresh.mockImplementation(() => new Promise(() => undefined));

    renderWithProviders(<OverviewPage />);
    await screen.findByText('8,132', { selector: '.kpi-value' });
    const runButton = screen.getByRole('button', { name: 'Run pipeline' });
    expect(runButton).toBeEnabled();
    fireEvent.click(runButton);

    await waitFor(() => {
      const busyButton = screen.getByRole('button', { name: /Running pipeline/i });
      expect(busyButton).toBeDisabled();
      expect(busyButton).toHaveAttribute('aria-busy', 'true');
    });
    expect(mocked.triggerRefresh).toHaveBeenCalledTimes(1);
  });

  it('explains a 409 conflict when a refresh is already running', async () => {
    mocked.triggerRefresh.mockReset();
    mocked.triggerRefresh.mockRejectedValue(new ApiRequestError(409, 'refresh_in_progress', 'A refresh is already running'));

    renderWithProviders(<OverviewPage />);
    await screen.findByText('8,132', { selector: '.kpi-value' });
    fireEvent.click(screen.getByRole('button', { name: 'Run pipeline' }));

    expect(await screen.findByText('A refresh is already running')).toBeInTheDocument();
    expect(screen.getByText('A refresh is already running')).toBeInTheDocument();
  });

  it('shows an empty-mart hint when no municipalities have been built', async () => {
    mocked.overview.mockResolvedValue({
      ...sampleOverview,
      totals: { ...sampleOverview.totals, municipalities: 0, population: 0, companies: 0, fuelStations: 0, matchedFuelStations: 0, avgDieselPrice: null, avgPetrol95Price: null, municipalitiesWithWarnings: 0 },
      quality: { total: 0, pass: 0, warn: 0, fail: 0, passRate: 0 },
      lastRefresh: null,
      topMunicipalities: [],
      provinceHighlights: [],
      sources: [],
    });

    renderWithProviders(<OverviewPage />);
    expect(await screen.findByText('No mart data yet')).toBeInTheDocument();
    expect(screen.getByText('No province data yet')).toBeInTheDocument();
    expect(screen.getByText('No quality checks yet')).toBeInTheDocument();
    expect(screen.getByText('No pipeline runs yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Run pipeline' })).toBeInTheDocument();
  });
});
