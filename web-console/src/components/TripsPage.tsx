import { useState } from 'react';
import { get } from '../api';
import { byLineCode, formatDateTime, stationNames } from '../format';
import { useLoad } from '../hooks';
import type { Permissions } from '../permissions';
import { TRIP_STATUSES, type Line, type Page, type Station, type Trip, type TripStatus } from '../types';
import { DispatchPanel } from './DispatchPanel';
import { Badge, ErrorBanner, Loading } from './Feedback';
import { TripActions } from './TripActions';

const PAGE_SIZE = 20;

export function TripsPage({ permissions }: { permissions: Permissions }) {
  const [status, setStatus] = useState<TripStatus | ''>('SCHEDULED');
  const [line, setLine] = useState('');
  const [page, setPage] = useState(0);

  const params = new URLSearchParams({ page: String(page), size: String(PAGE_SIZE) });
  if (status) params.set('status', status);
  if (line) params.set('line', line);
  const query = params.toString();

  const trips = useLoad(() => get<Page<Trip>>(`/api/trips?${query}`), [query], 15_000);
  const lines = useLoad(() => get<Line[]>('/api/lines'), []);
  const stations = useLoad(() => get<Station[]>('/api/stations'), []);
  const names = stationNames(stations.data);
  const sortedLines = [...(lines.data ?? [])].sort(byLineCode);

  return (
    <section>
      <h2>Trips</h2>
      {permissions.dispatch && <DispatchPanel lines={sortedLines} names={names} onScheduled={trips.reload} />}
      <ErrorBanner message={trips.error} />
      <div className="toolbar">
        <label>
          Status
          <select
            value={status}
            onChange={(e) => {
              setStatus(e.target.value as TripStatus | '');
              setPage(0);
            }}
          >
            <option value="">all</option>
            {TRIP_STATUSES.map((s) => (
              <option key={s} value={s}>
                {s.toLowerCase()}
              </option>
            ))}
          </select>
        </label>
        <label>
          Line
          <select
            value={line}
            onChange={(e) => {
              setLine(e.target.value);
              setPage(0);
            }}
          >
            <option value="">all</option>
            {sortedLines.map((l) => (
              <option key={l.code} value={l.code}>
                {l.code} · {l.name}
              </option>
            ))}
          </select>
        </label>
        <span className="muted">updates every 15 s</span>
      </div>
      {trips.loading && !trips.data && <Loading what="trips" />}
      <table>
        <thead>
          <tr>
            <th>#</th>
            <th>Train</th>
            <th>Line</th>
            <th>Route</th>
            <th>Departure</th>
            <th>Position</th>
            <th>Status</th>
            {permissions.dispatch && <th>Actions</th>}
          </tr>
        </thead>
        <tbody>
          {trips.data?.content.map((trip) => (
            <tr key={trip.id}>
              <td>{trip.id}</td>
              <td>{trip.trainNumber}</td>
              <td>{trip.lineCode}</td>
              <td>
                {names(trip.origin)} → {names(trip.destination)}
              </td>
              <td>
                {formatDateTime(trip.scheduledDeparture)}
                {trip.delayMinutes > 0 && <span className="delay"> +{trip.delayMinutes} min</span>}
              </td>
              <td>{trip.status === 'DEPARTED' ? names(trip.currentStation ?? trip.origin) : '–'}</td>
              <td>
                <Badge value={trip.status} />
                {trip.cancelReason && <div className="muted small">{trip.cancelReason}</div>}
              </td>
              {permissions.dispatch && (
                <td>
                  <TripActions trip={trip} names={names} onDone={trips.reload} />
                </td>
              )}
            </tr>
          ))}
        </tbody>
      </table>
      {trips.data && (
        <div className="pager">
          <button type="button" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            ← Previous
          </button>
          <span>
            page {trips.data.page + 1} of {Math.max(trips.data.totalPages, 1)} · {trips.data.totalElements} trips
          </span>
          <button type="button" disabled={page + 1 >= trips.data.totalPages} onClick={() => setPage((p) => p + 1)}>
            Next →
          </button>
        </div>
      )}
    </section>
  );
}
