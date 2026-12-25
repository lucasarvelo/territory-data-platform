import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { renderWithProviders } from '../test/render';
import { sampleQuality } from '../test/fixtures';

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

import { DataQualityPage } from './DataQualityPage';
import { api } from '../lib/api';

const mocked = vi.mocked(api);

beforeEach(() => {
  vi.clearAllMocks();
  mocked.quality.mockReset();
  mocked.quality.mockResolvedValue(sampleQuality);
});

describe('DataQualityPage', () => {
  it('renders summary cards, build run metadata and quality checks with status badges', async () => {
    renderWithProviders(<DataQualityPage />);
    expect(screen.getByRole('heading', { level: 1, name: 'Data quality' })).toBeInTheDocument();

    const table = await screen.findByRole('table');
    expect(await within(table).findByText('Population rows present')).toBeInTheDocument();
    expect(within(table).getByText('Fuel coordinates bounds')).toBeInTheDocument();
    expect(within(table).getByText('Companies municipality coverage')).toBeInTheDocument();

    // summary cards (3 checks: 1 pass, 1 warn, 1 fail => 33.3%)
    expect(screen.getAllByText('33.3%').length).toBeGreaterThan(0);
    expect(screen.getByText('1 of 3 checks passing')).toBeInTheDocument();
    expect(screen.getByText('Passed checks')).toBeInTheDocument();
    expect(screen.getByText('Warnings', { selector: '.kpi-label' })).toBeInTheDocument();
    expect(screen.getByText('Failed checks')).toBeInTheDocument();
    expect(screen.getByText(/8,132 population rows in the latest snapshot/)).toBeInTheDocument();
    expect(screen.getByText(/1,207 offending rows/)).toBeInTheDocument();
    expect(screen.getByText(/85.2% coverage/)).toBeInTheDocument();

    // table status labels and affected counts
    expect(within(table).getByText('Pass')).toBeInTheDocument();
    expect(within(table).getByText('Warning')).toBeInTheDocument();
    expect(within(table).getByText('Fail')).toBeInTheDocument();
    expect(within(table).getByText('1,207')).toBeInTheDocument();
    expect(within(table).getAllByText('of 8,132').length).toBeGreaterThanOrEqual(1);
    expect(within(table).getAllByText('Completeness', { selector: '.dimension-chip' }).length).toBeGreaterThanOrEqual(2);

    // failed coverage check links to filtered municipalities
    const link = screen.getByRole('link', { name: /View affected municipalities/i });
    expect(link).toHaveAttribute('href', '/territories?dq=WARN');
  });

  it('links the latest build run to the pipeline run detail', async () => {
    renderWithProviders(<DataQualityPage />);
    await screen.findByRole('table');
    expect(screen.getAllByText('#RUN-0004').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByRole('link', { name: /Inspect build run/i })).toHaveAttribute('href', '/pipeline?run=4');
    expect(screen.getByText(/Checks run 25 Dec 2026/i)).toBeInTheDocument();
  });

  it('filters checks by status', async () => {
    renderWithProviders(<DataQualityPage />);
    const table = await screen.findByRole('table');
    await within(table).findByText('Population rows present');

    fireEvent.click(screen.getByRole('button', { name: /^Failed/ }));
    await waitFor(() => expect(screen.getByText('1 of 3 checks')).toBeInTheDocument());
    expect(within(table).getByText('Companies municipality coverage')).toBeInTheDocument();
    expect(within(table).queryByText('Population rows present')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /^Warnings/ }));
    await waitFor(() => expect(screen.getByText('1 of 3 checks')).toBeInTheDocument());
    expect(within(table).getByText('Fuel coordinates bounds')).toBeInTheDocument();
    expect(within(table).queryByText('Companies municipality coverage')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /^Passed/ }));
    await waitFor(() => expect(within(table).getByText('Population rows present')).toBeInTheDocument());
    expect(within(table).queryByText('Fuel coordinates bounds')).not.toBeInTheDocument();
  });

  it('shows the empty state when no checks exist', async () => {
    mocked.quality.mockResolvedValue({
      run: null,
      summary: { total: 0, pass: 0, warn: 0, fail: 0, passRate: 0 },
      checks: [],
      checkedAt: null,
      runId: null,
    });
    renderWithProviders(<DataQualityPage />);
    expect(await screen.findByText('No quality checks yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Go to overview' })).toBeInTheDocument();
  });

  it('shows an error state and retries', async () => {
    mocked.quality.mockReset();
    mocked.quality.mockRejectedValueOnce(new Error('Quality API offline')).mockResolvedValue(sampleQuality);
    renderWithProviders(<DataQualityPage />);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Quality API offline');
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    const table = await screen.findByRole('table');
    expect(await within(table).findByText('Population rows present')).toBeInTheDocument();
    expect(mocked.quality).toHaveBeenCalledTimes(2);
  });
});
