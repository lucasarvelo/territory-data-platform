import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { renderWithProviders } from '../test/render';
import { sampleOverview, sampleRunDetail, sampleRuns } from '../test/fixtures';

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

import { PipelinePage } from './PipelinePage';
import { ApiRequestError, api } from '../lib/api';

const mocked = vi.mocked(api);

beforeEach(() => {
  vi.clearAllMocks();
  mocked.runs.mockReset();
  mocked.overview.mockReset();
  mocked.run.mockReset();
  mocked.triggerRefresh.mockReset();
  mocked.runs.mockResolvedValue({ items: sampleRuns });
  mocked.overview.mockResolvedValue(sampleOverview);
  mocked.run.mockResolvedValue(sampleRunDetail);
  mocked.triggerRefresh.mockResolvedValue({ accepted: true, trigger: 'MANUAL', message: 'Pipeline refresh started' });
});

describe('PipelinePage', () => {
  it('renders run history with statuses, flow steps and latest build banner', async () => {
    renderWithProviders(<PipelinePage />, { route: '/pipeline' });

    const table = await screen.findByRole('table');
    expect(await within(table).findByText('#RUN-0004')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Pipeline runs' })).toBeInTheDocument();

    // statuses: Completed, Warning, Failed, Running-capable status pill labels
    expect(screen.getAllByText('Warning').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Completed').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Failed').length).toBeGreaterThan(0);
    expect(screen.getByText('Marts rebuilt; DQ checks: 9 pass, 3 warn, 0 fail', { selector: '.run-banner-message' })).toBeInTheDocument();

    // pipeline flow uses latest run per job
    const flow = screen.getByRole('list', { name: 'Pipeline jobs' });
    expect(within(flow).getByText('Ingest population')).toBeInTheDocument();
    expect(within(flow).getByText('Ingest companies')).toBeInTheDocument();
    expect(within(flow).getByText('Ingest fuel prices')).toBeInTheDocument();
    expect(within(flow).getByText('Build marts & DQ')).toBeInTheDocument();

    // standalone vs SCDF note
    expect(screen.getByText(/this live demo runs the jobs in-process/i)).toBeInTheDocument();
    expect(screen.getByText(/SCDF is not connected in this live demo/i)).toBeInTheDocument();

    // 4 runs + header row
    expect(within(table).getAllByRole('row')).toHaveLength(5);
    expect(screen.getByText(/4 of 4 runs/)).toBeInTheDocument();
  });

  it('filters runs by status and date range', async () => {
    renderWithProviders(<PipelinePage />, { route: '/pipeline' });
    const table = await screen.findByRole('table');
    await within(table).findByText('#RUN-0004');

    fireEvent.click(screen.getByRole('button', { name: /^Failed/ }));
    await waitFor(() => expect(screen.getByText(/1 of 4 runs/)).toBeInTheDocument());
    expect(screen.getByText('Job failed: simulated failure')).toBeInTheDocument();
    expect(within(table).queryByText('#RUN-0004')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /^Warning/ }));
    await waitFor(() => expect(screen.getByText(/2 of 4 runs/)).toBeInTheDocument());

    fireEvent.click(screen.getByRole('button', { name: /^All/ }));
    await waitFor(() => expect(screen.getByText(/4 of 4 runs/)).toBeInTheDocument());

    // Time filter with old data (Dec 2026) against the current clock yields 0 runs for the last hour.
    fireEvent.change(screen.getByLabelText('Date range'), { target: { value: '1h' } });
    await waitFor(() => expect(screen.getByText('No runs match these filters')).toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => expect(screen.getByText(/4 of 4 runs/)).toBeInTheDocument());
  });

  it('opens the run detail drawer with step metrics and log viewer, and closes on Escape', async () => {
    renderWithProviders(<PipelinePage />, { route: '/pipeline' });
    const table = await screen.findByRole('table');
    await within(table).findByText('#RUN-0004');

    fireEvent.click(screen.getByRole('button', { name: 'View run #RUN-0004' }));
    const dialog = await screen.findByRole('dialog');
    expect(mocked.run).toHaveBeenCalledWith(4);
    expect(within(dialog).getByText('Run completed with warnings')).toBeInTheDocument();
    expect(within(dialog).getAllByText('buildMartsStep').length).toBeGreaterThanOrEqual(1);
    expect(within(dialog).getByText('Step metrics')).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Copy logs' })).toBeInTheDocument();
    expect(within(dialog).getByText(/\[run#4\] job=buildMartsJob/)).toBeInTheDocument();
    expect(within(dialog).getByText('Marts rebuilt; DQ checks: 10 pass, 1 warn, 1 fail')).toBeInTheDocument();

    fireEvent.keyDown(document, { key: 'Escape' });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('renders the failed run banner in the detail drawer', async () => {
    mocked.run.mockResolvedValue({
      run: sampleRuns[3],
      steps: [
        {
          stepName: 'ingestPopulationStep',
          status: 'FAILED',
          readCount: 3,
          writeCount: 2,
          skippedCount: 1,
          durationMs: 120,
          startedAt: '2026-12-25T12:12:16Z',
          finishedAt: '2026-12-25T12:12:17Z',
          exitMessage: 'skip limit exceeded',
        },
      ],
      logLines: ['[run#1] job=ingestPopulationJob trigger=MANUAL status=FAILED', '[result] Job failed: simulated failure'],
    });
    renderWithProviders(<PipelinePage />, { route: '/pipeline?run=1' });
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Run failed')).toBeInTheDocument();
    expect(within(dialog).getByText('Job failed: simulated failure')).toBeInTheDocument();
  });

  it('disables the refresh button while a refresh request is in flight', async () => {
    mocked.triggerRefresh.mockReset();
    mocked.triggerRefresh.mockImplementation(() => new Promise(() => undefined));
    renderWithProviders(<PipelinePage />, { route: '/pipeline' });
    const table = await screen.findByRole('table');
    await within(table).findByText('#RUN-0004');

    fireEvent.click(screen.getByRole('button', { name: 'Run pipeline' }));
    await waitFor(() => {
      const button = screen.getByRole('button', { name: /Running pipeline/i });
      expect(button).toBeDisabled();
      expect(button).toHaveAttribute('aria-busy', 'true');
    });
    expect(mocked.triggerRefresh).toHaveBeenCalledTimes(1);
  });

  it('handles the 409 conflict when triggering while a refresh is running', async () => {
    mocked.triggerRefresh.mockReset();
    mocked.triggerRefresh.mockRejectedValue(new ApiRequestError(409, 'refresh_in_progress', 'A refresh is already running'));
    renderWithProviders(<PipelinePage />, { route: '/pipeline' });
    const table = await screen.findByRole('table');
    await within(table).findByText('#RUN-0004');

    fireEvent.click(screen.getByRole('button', { name: 'Run pipeline' }));
    expect(await screen.findByText('A refresh is already running')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: /Running pipeline/i })).toBeDisabled());
  });

  it('shows an empty state when there are no runs', async () => {
    mocked.runs.mockResolvedValue({ items: [] });
    renderWithProviders(<PipelinePage />, { route: '/pipeline' });
    expect(await screen.findByText('No pipeline runs yet')).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: /Run pipeline/i }).length).toBeGreaterThanOrEqual(1);
  });
});
