import { useState } from 'react';
import { errorText, post } from '../api';
import type { StationNames } from '../format';
import { tripActions, type TripAction } from '../permissions';
import type { Trip } from '../types';

type Mode = Extract<TripAction, 'position' | 'delay' | 'cancel'>;

/**
 * Dispatcher actions for one trip, offered only where the dispatch service allows them (see tripActions).
 * Actions that need input open a small inline form instead of a browser prompt.
 */
export function TripActions({ trip, names, onDone }: { trip: Trip; names: StationNames; onDone: () => void }) {
  const [mode, setMode] = useState<Mode>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const [station, setStation] = useState('');
  const [minutes, setMinutes] = useState('10');
  const [reason, setReason] = useState('');

  const actions = tripActions(trip.status);
  if (actions.length === 0) {
    return null;
  }
  // a position report can only move forward: the stations after the current one (none passed yet: all after origin)
  const passed = trip.currentStation ? trip.route.indexOf(trip.currentStation) : 0;
  const ahead = trip.route.slice(Math.max(passed, 0) + 1);

  async function run(path: string, body?: unknown) {
    setBusy(true);
    setError(undefined);
    try {
      await post(`/api/trips/${trip.id}/${path}`, body);
      setMode(undefined);
      setReason('');
      onDone();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  function open(next: Mode) {
    setError(undefined);
    setMode(mode === next ? undefined : next);
    if (next === 'position') {
      setStation(ahead[0] ?? '');
    }
  }

  return (
    <div className="trip-actions">
      <div className="buttons">
        {actions.includes('depart') && (
          <button type="button" disabled={busy} onClick={() => run('depart')}>
            Depart
          </button>
        )}
        {actions.includes('position') && ahead.length > 0 && (
          <button type="button" disabled={busy} onClick={() => open('position')}>
            Report position
          </button>
        )}
        {actions.includes('delay') && (
          <button type="button" disabled={busy} onClick={() => open('delay')}>
            Delay
          </button>
        )}
        {actions.includes('arrive') && (
          <button type="button" disabled={busy} onClick={() => run('arrive')}>
            Arrive
          </button>
        )}
        {actions.includes('cancel') && (
          <button type="button" className="danger" disabled={busy} onClick={() => open('cancel')}>
            Cancel
          </button>
        )}
      </div>

      {mode === 'position' && (
        <div className="inline-form">
          <select aria-label="Current station" value={station} onChange={(e) => setStation(e.target.value)}>
            {ahead.map((code) => (
              <option key={code} value={code}>
                {names(code)}
              </option>
            ))}
          </select>
          <button type="button" disabled={busy || !station} onClick={() => run('position', { stationCode: station })}>
            Report
          </button>
        </div>
      )}
      {mode === 'delay' && (
        <div className="inline-form">
          <input
            aria-label="Delay in minutes"
            type="number"
            min={1}
            max={1440}
            value={minutes}
            onChange={(e) => setMinutes(e.target.value)}
          />
          <input aria-label="Delay reason" placeholder="reason (optional)" value={reason} onChange={(e) => setReason(e.target.value)} />
          <button
            type="button"
            disabled={busy || !(Number(minutes) >= 1)}
            onClick={() => run('delay', { minutes: Number(minutes), reason: reason || undefined })}
          >
            Report delay
          </button>
        </div>
      )}
      {mode === 'cancel' && (
        <div className="inline-form">
          <input aria-label="Cancel reason" placeholder="reason (optional)" value={reason} onChange={(e) => setReason(e.target.value)} />
          <button type="button" className="danger" disabled={busy} onClick={() => run('cancel', { reason: reason || undefined })}>
            Confirm cancel
          </button>
        </div>
      )}
      {error && (
        <p className="error-text" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
