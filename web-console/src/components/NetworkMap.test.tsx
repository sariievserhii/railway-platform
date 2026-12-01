import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { Line, Station } from '../types';
import { fitProjection, NetworkMap } from './NetworkMap';

const station = (code: string, latitude: number, longitude: number, active = true): Station => ({
  id: 0, code, name: code, city: code, platforms: 4, latitude, longitude, active, version: 0,
});
const line = (code: string, stops: string[], status: Line['status'] = 'OPEN'): Line => ({
  id: 0, code, name: code, maxSpeedKmh: 120, electrified: true, status, stationsVerified: true, lengthKm: 100,
  stops: stops.map((stationCode, i) => ({ order: i + 1, stationCode, distanceKm: i * 50 })),
});

const stations = [
  station('SARAJEVO', 43.86, 18.4),
  station('DOBOJ', 44.73, 18.09),
  station('BANJA-LUKA', 44.78, 17.19),
  station('TUZLA', 44.54, 18.68),
  station('UNPLACED', 0, 0),
];
stations[4] = { ...stations[4]!, latitude: null, longitude: null };

describe('fitProjection', () => {
  it('puts north up and west left', () => {
    const p = fitProjection(stations)!;
    const sarajevo = p.project(stations[0]!);
    const doboj = p.project(stations[1]!);
    const banjaLuka = p.project(stations[2]!);
    expect(doboj.y).toBeLessThan(sarajevo.y); // Doboj is north of Sarajevo
    expect(banjaLuka.x).toBeLessThan(doboj.x); // Banja Luka is west of Doboj
  });

  it('returns null when no station has coordinates', () => {
    expect(fitProjection([stations[4]!])).toBeNull();
  });
});

describe('NetworkMap', () => {
  it('draws every line, every located station, and labels junctions and line ends', () => {
    const { container } = render(
      <NetworkMap
        stations={stations}
        lines={[line('L12', ['SARAJEVO', 'DOBOJ', 'BANJA-LUKA']), line('L13', ['DOBOJ', 'TUZLA'], 'CLOSED')]}
      />,
    );
    expect(screen.getByRole('img', { name: 'Railway network map' })).toBeInTheDocument();
    expect(container.querySelectorAll('polyline')).toHaveLength(2);
    expect(container.querySelector('[data-line="L13"]')).toHaveClass('map-line-closed');
    expect(container.querySelectorAll('circle')).toHaveLength(4); // UNPLACED has no coordinates
    expect(container.querySelector('[data-station="DOBOJ"] circle')).toHaveClass('junction');
    const labels = [...container.querySelectorAll('text')].map((t) => t.textContent).sort();
    expect(labels).toEqual(['BANJA-LUKA', 'DOBOJ', 'SARAJEVO', 'TUZLA']);
  });
});
