import type { Line, Station } from './types';

const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });

export function formatDateTime(iso: string | null | undefined): string {
  return iso ? dateTime.format(new Date(iso)) : '–';
}

/** Lines in natural order: L1, L2 … L10 (not L1, L10, L2). */
export function byLineCode(a: Line, b: Line): number {
  return a.code.localeCompare(b.code, undefined, { numeric: true });
}

export type StationNames = (code: string | null | undefined) => string;

export function stationNames(stations: readonly Station[] | undefined): StationNames {
  const names = new Map((stations ?? []).map((s) => [s.code, s.name]));
  return (code) => (code ? (names.get(code) ?? code) : '–');
}

/** Value for an <input type="datetime-local">: local time, one hour from now, minutes rounded to 5. */
export function inOneHourLocal(now = new Date()): string {
  const d = new Date(now.getTime() + 60 * 60 * 1000);
  d.setMinutes(Math.ceil(d.getMinutes() / 5) * 5, 0, 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
