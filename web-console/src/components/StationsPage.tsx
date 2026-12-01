import { useState } from 'react';
import { errorText, get, patch } from '../api';
import { useLoad } from '../hooks';
import type { Permissions } from '../permissions';
import type { Station } from '../types';
import { Badge, ErrorBanner, Loading } from './Feedback';

export function StationsPage({ permissions }: { permissions: Permissions }) {
  const stations = useLoad(() => get<Station[]>('/api/stations'), []);
  const [filter, setFilter] = useState('');
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState<string>();

  const query = filter.trim().toLowerCase();
  const shown = (stations.data ?? [])
    .filter((s) => !query || [s.code, s.name, s.city].some((v) => v.toLowerCase().includes(query)))
    .sort((a, b) => a.name.localeCompare(b.name));

  async function setActive(station: Station, active: boolean) {
    setBusy(station.code);
    setError(undefined);
    try {
      await patch(`/api/stations/${encodeURIComponent(station.code)}/active?value=${active}`);
      stations.reload();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(undefined);
    }
  }

  return (
    <section>
      <h2>Stations</h2>
      <ErrorBanner message={stations.error ?? error} />
      <input
        className="filter"
        type="search"
        aria-label="Filter stations"
        placeholder="Filter by name, city or code"
        value={filter}
        onChange={(e) => setFilter(e.target.value)}
      />
      {stations.loading && !stations.data && <Loading what="stations" />}
      <table>
        <thead>
          <tr>
            <th>Code</th>
            <th>Name</th>
            <th>City</th>
            <th>Platforms</th>
            <th>State</th>
            {permissions.manageNetwork && <th aria-label="Actions" />}
          </tr>
        </thead>
        <tbody>
          {shown.map((station) => (
            <tr key={station.code}>
              <td>{station.code}</td>
              <td>{station.name}</td>
              <td>{station.city}</td>
              <td>{station.platforms}</td>
              <td>
                <Badge value={station.active ? 'ACTIVE' : 'INACTIVE'} />
              </td>
              {permissions.manageNetwork && (
                <td>
                  <button
                    type="button"
                    disabled={busy === station.code}
                    onClick={() => setActive(station, !station.active)}
                  >
                    {station.active ? 'Deactivate' : 'Activate'}
                  </button>
                </td>
              )}
            </tr>
          ))}
        </tbody>
      </table>
      <p className="muted">
        {shown.length} of {stations.data?.length ?? 0} stations
      </p>
    </section>
  );
}
