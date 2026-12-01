import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import type { Station } from '../types';

// fresh spies per test (see TripActions.test.tsx: Vitest 5 and reset spies that reject)
let get: Mock = vi.fn();
let patch: Mock = vi.fn();
vi.mock('../api', () => ({
  get: (...args: unknown[]) => get(...args),
  patch: (...args: unknown[]) => patch(...args),
  errorText: (e: unknown) => (e instanceof Error ? e.message : String(e)),
}));

const { StationsPage } = await import('./StationsPage');

const stations: Station[] = [
  { id: 1, code: 'NIS', name: 'Niš', city: 'Niš', platforms: 7, latitude: 43.3, longitude: 21.9, active: true, version: 0 },
  { id: 2, code: 'BAR', name: 'Bar', city: 'Bar', platforms: 5, latitude: 42.1, longitude: 19.1, active: false, version: 0 },
];

describe('StationsPage', () => {
  beforeEach(() => {
    get = vi.fn().mockResolvedValue(stations);
    patch = vi.fn().mockResolvedValue({});
  });

  it('shows stations to a viewer without any change controls', async () => {
    render(<StationsPage permissions={{ manageNetwork: false, dispatch: false }} />);
    expect(await screen.findByText('NIS')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('lets an operator deactivate and activate stations', async () => {
    render(<StationsPage permissions={{ manageNetwork: true, dispatch: false }} />);
    await userEvent.click(await screen.findByRole('button', { name: 'Deactivate' }));
    expect(patch).toHaveBeenCalledWith('/api/stations/NIS/active?value=false');
    await userEvent.click(screen.getByRole('button', { name: 'Activate' }));
    expect(patch).toHaveBeenCalledWith('/api/stations/BAR/active?value=true');
  });

  it('filters by name, city or code, diacritics included', async () => {
    render(<StationsPage permissions={{ manageNetwork: false, dispatch: false }} />);
    await screen.findByText('NIS');
    await userEvent.type(screen.getByLabelText('Filter stations'), 'niš');
    expect(screen.getByText('NIS')).toBeInTheDocument();
    expect(screen.queryByText('BAR')).not.toBeInTheDocument();
    expect(screen.getByText('1 of 2 stations')).toBeInTheDocument();
  });

  it('shows a load error', async () => {
    get = vi.fn().mockRejectedValue(new Error('station-service is temporarily unavailable.'));
    render(<StationsPage permissions={{ manageNetwork: false, dispatch: false }} />);
    expect(await screen.findByRole('alert')).toHaveTextContent('station-service is temporarily unavailable.');
  });
});
