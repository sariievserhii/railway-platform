import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import type { Trip } from '../types';

// a fresh spy per test: in Vitest 5, clearing or resetting a spy (mockClear/mockReset) makes a later rejection from
// it fail the test even though the component handles that rejection
let post: Mock = vi.fn();
vi.mock('../api', () => ({
  post: (...args: unknown[]) => post(...args),
  errorText: (e: unknown) => (e instanceof Error ? e.message : String(e)),
}));

const { TripActions } = await import('./TripActions');

const names = (code: string | null | undefined) => code ?? '–';

function trip(overrides: Partial<Trip>): Trip {
  return {
    id: 42,
    trainNumber: 'GR-IC-1',
    lineCode: 'L10',
    origin: 'THESSALONIKI',
    destination: 'ATHINA',
    route: ['THESSALONIKI', 'LARISSA', 'LIANOKLADI', 'THIVA', 'ATHINA'],
    scheduledDeparture: '2026-12-02T07:00:00Z',
    actualDeparture: null,
    actualArrival: null,
    currentStation: null,
    delayMinutes: 0,
    status: 'SCHEDULED',
    cancelReason: null,
    ...overrides,
  };
}

describe('TripActions', () => {
  beforeEach(() => {
    post = vi.fn();
  });

  it('offers depart, delay and cancel for a scheduled trip, but not arrive', () => {
    render(<TripActions trip={trip({})} names={names} onDone={() => {}} />);
    expect(screen.getByRole('button', { name: 'Depart' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delay' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Arrive' })).not.toBeInTheDocument();
  });

  it('offers nothing for a finished trip', () => {
    const { container } = render(<TripActions trip={trip({ status: 'ARRIVED' })} names={names} onDone={() => {}} />);
    expect(container).toBeEmptyDOMElement();
  });

  it('departs a trip and tells the page to reload', async () => {
    post.mockResolvedValue({});
    const onDone = vi.fn();
    render(<TripActions trip={trip({})} names={names} onDone={onDone} />);
    await userEvent.click(screen.getByRole('button', { name: 'Depart' }));
    expect(post).toHaveBeenCalledWith('/api/trips/42/depart', undefined);
    expect(onDone).toHaveBeenCalledOnce();
  });

  it('only offers stations ahead of the current position', async () => {
    render(<TripActions trip={trip({ status: 'DEPARTED', currentStation: 'LARISSA' })} names={names} onDone={() => {}} />);
    await userEvent.click(screen.getByRole('button', { name: 'Report position' }));
    const options = screen.getAllByRole('option').map((o) => o.textContent);
    expect(options).toEqual(['LIANOKLADI', 'THIVA', 'ATHINA']);
  });

  it('reports a delay with minutes and reason', async () => {
    post.mockResolvedValue({});
    render(<TripActions trip={trip({})} names={names} onDone={() => {}} />);
    await userEvent.click(screen.getByRole('button', { name: 'Delay' }));
    await userEvent.clear(screen.getByLabelText('Delay in minutes'));
    await userEvent.type(screen.getByLabelText('Delay in minutes'), '25');
    await userEvent.type(screen.getByLabelText('Delay reason'), 'signal failure');
    await userEvent.click(screen.getByRole('button', { name: 'Report delay' }));
    expect(post).toHaveBeenCalledWith('/api/trips/42/delay', { minutes: 25, reason: 'signal failure' });
  });

  it('shows why the service refused an action', async () => {
    post.mockImplementation(async () => {
      throw new Error('Trip 42 is DEPARTED and cannot depart');
    });
    render(<TripActions trip={trip({})} names={names} onDone={() => {}} />);
    await userEvent.click(screen.getByRole('button', { name: 'Depart' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Trip 42 is DEPARTED and cannot depart');
  });
});
