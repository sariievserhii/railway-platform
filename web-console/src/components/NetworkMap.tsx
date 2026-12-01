import type { Line, Station } from '../types';

const WIDTH = 960;
const PADDING = 40;

interface Point {
  x: number;
  y: number;
}

/**
 * Equirectangular projection fitted to the stations: good enough for a schematic of a few countries, and it needs
 * no map tiles from a third-party server (nothing leaves the browser, and the CSP stays strict).
 */
export function fitProjection(stations: readonly Station[]): { height: number; project: (s: Station) => Point } | null {
  const located = stations.filter((s) => s.latitude != null && s.longitude != null);
  if (located.length === 0) {
    return null;
  }
  const lats = located.map((s) => s.latitude as number);
  const lons = located.map((s) => s.longitude as number);
  const [minLat, maxLat] = [Math.min(...lats), Math.max(...lats)];
  const [minLon, maxLon] = [Math.min(...lons), Math.max(...lons)];
  // a degree of longitude shrinks towards the poles
  const xScale = Math.cos((((minLat + maxLat) / 2) * Math.PI) / 180);
  const spanX = Math.max((maxLon - minLon) * xScale, 0.01);
  const spanY = Math.max(maxLat - minLat, 0.01);
  const scale = (WIDTH - 2 * PADDING) / spanX;
  return {
    height: Math.round(spanY * scale + 2 * PADDING),
    project: (s) => ({
      x: PADDING + ((s.longitude as number) - minLon) * xScale * scale,
      y: PADDING + (maxLat - (s.latitude as number)) * scale,
    }),
  };
}

interface Props {
  stations: readonly Station[];
  lines: readonly Line[];
  selectedLine?: string | undefined;
  onSelectLine?: (code: string) => void;
}

export function NetworkMap({ stations, lines, selectedLine, onSelectLine }: Props) {
  const projection = fitProjection(stations);
  if (!projection) {
    return <p className="muted">No station coordinates to draw a map.</p>;
  }
  const byCode = new Map(stations.map((s) => [s.code, s]));
  const linesAt = new Map<string, number>();
  for (const line of lines) {
    for (const stop of line.stops) {
      linesAt.set(stop.stationCode, (linesAt.get(stop.stationCode) ?? 0) + 1);
    }
  }
  // label junctions and line ends, not every station (the map stays readable)
  const labelled = new Set<string>();
  for (const line of lines) {
    const first = line.stops[0];
    const last = line.stops[line.stops.length - 1];
    if (first) labelled.add(first.stationCode);
    if (last) labelled.add(last.stationCode);
  }
  for (const [code, count] of linesAt) {
    if (count > 1) labelled.add(code);
  }

  return (
    <svg
      className="network-map"
      viewBox={`0 0 ${WIDTH} ${projection.height}`}
      role="img"
      aria-label="Railway network map"
    >
      {lines.map((line) => {
        const points = line.stops
          .map((stop) => byCode.get(stop.stationCode))
          .filter((s): s is Station => s?.latitude != null && s.longitude != null)
          .map(projection.project);
        const selected = line.code === selectedLine;
        return (
          <polyline
            key={line.code}
            data-line={line.code}
            className={`map-line map-line-${line.status.toLowerCase()}${selected ? ' selected' : ''}`}
            points={points.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')}
            onClick={() => onSelectLine?.(line.code)}
          >
            <title>{`${line.code} ${line.name} (${line.status})`}</title>
          </polyline>
        );
      })}
      {stations
        .filter((s) => s.latitude != null && s.longitude != null)
        .map((station) => {
          const p = projection.project(station);
          return (
            <g key={station.code} data-station={station.code}>
              <circle
                className={`map-station${station.active ? '' : ' inactive'}${(linesAt.get(station.code) ?? 0) > 1 ? ' junction' : ''}`}
                cx={p.x.toFixed(1)}
                cy={p.y.toFixed(1)}
                r={(linesAt.get(station.code) ?? 0) > 1 ? 5 : 3.5}
              >
                <title>{`${station.name}, ${station.city}${station.active ? '' : ' (inactive)'}`}</title>
              </circle>
              {labelled.has(station.code) && (
                <text className="map-label" x={(p.x + 7).toFixed(1)} y={(p.y - 6).toFixed(1)}>
                  {station.name}
                </text>
              )}
            </g>
          );
        })}
    </svg>
  );
}
