import { useState } from 'react';
import { errorText, get, patch } from '../api';
import { byLineCode, stationNames } from '../format';
import { useLoad } from '../hooks';
import type { Permissions } from '../permissions';
import { LINE_STATUSES, type Line, type LineStatus, type Station } from '../types';
import { Badge, ErrorBanner, Loading } from './Feedback';
import { NetworkMap } from './NetworkMap';

export function NetworkPage({ permissions }: { permissions: Permissions }) {
  const lines = useLoad(() => get<Line[]>('/api/lines'), []);
  const stations = useLoad(() => get<Station[]>('/api/stations'), []);
  const [selected, setSelected] = useState<string>();

  const sorted = [...(lines.data ?? [])].sort(byLineCode);
  const names = stationNames(stations.data);
  const selectedLine = sorted.find((l) => l.code === selected);

  return (
    <section>
      <h2>Network</h2>
      <ErrorBanner message={lines.error ?? stations.error} />
      {(lines.loading || stations.loading) && !lines.data && <Loading what="the network" />}
      {lines.data && stations.data && (
        <div className="network">
          <NetworkMap stations={stations.data} lines={sorted} selectedLine={selected} onSelectLine={setSelected} />
          <p className="legend">
            <span className="swatch swatch-open" /> open <span className="swatch swatch-maintenance" /> maintenance{' '}
            <span className="swatch swatch-closed" /> closed · click a line on the map, or its code in the table
          </p>
        </div>
      )}
      {selectedLine && (
        <p className="route">
          <strong>{selectedLine.code}</strong>{' '}
          {selectedLine.stops.map((s) => `${names(s.stationCode)} (${s.distanceKm} km)`).join(' → ')}
        </p>
      )}
      <table>
        <thead>
          <tr>
            <th>Line</th>
            <th>Name</th>
            <th>Length</th>
            <th>Max speed</th>
            <th>Traction</th>
            <th>Status</th>
            {permissions.manageNetwork && <th>Change status</th>}
          </tr>
        </thead>
        <tbody>
          {sorted.map((line) => (
            <tr key={line.code} className={line.code === selected ? 'selected' : undefined}>
              <td>
                {/* a real button: reachable and usable with the keyboard, unlike a clickable row */}
                <button
                  type="button"
                  className="link-button"
                  aria-pressed={line.code === selected}
                  aria-label={`Show line ${line.code} on the map`}
                  onClick={() => setSelected(line.code)}
                >
                  {line.code}
                </button>
              </td>
              <td>{line.name}</td>
              <td>{line.lengthKm} km</td>
              <td>{line.maxSpeedKmh} km/h</td>
              <td>{line.electrified ? 'electric' : 'diesel'}</td>
              <td>
                <Badge value={line.status} />
              </td>
              {permissions.manageNetwork && (
                <td>
                  <LineStatusControl line={line} onChanged={lines.reload} />
                </td>
              )}
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/** Operator action: open a line, put it into maintenance or close it (closing cancels its scheduled trips). */
function LineStatusControl({ line, onChanged }: { line: Line; onChanged: () => void }) {
  const [status, setStatus] = useState<LineStatus>(line.status);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);

  async function apply() {
    setBusy(true);
    setError(undefined);
    try {
      await patch(`/api/lines/${encodeURIComponent(line.code)}/status`, { status, reason: reason || undefined });
      setReason('');
      onChanged();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="inline-form">
      <select aria-label={`New status for ${line.code}`} value={status} onChange={(e) => setStatus(e.target.value as LineStatus)}>
        {LINE_STATUSES.map((s) => (
          <option key={s} value={s}>
            {s}
          </option>
        ))}
      </select>
      <input
        aria-label={`Reason for ${line.code}`}
        placeholder="reason (optional)"
        value={reason}
        onChange={(e) => setReason(e.target.value)}
      />
      <button type="button" disabled={busy || status === line.status} onClick={apply}>
        Apply
      </button>
      {error && <span className="error-text">{error}</span>}
    </div>
  );
}
