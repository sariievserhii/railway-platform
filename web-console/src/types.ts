// Response and request shapes of the railway API (mirrors the services' DTO records).

export type LineStatus = 'OPEN' | 'MAINTENANCE' | 'CLOSED';
export type TripStatus = 'SCHEDULED' | 'DEPARTED' | 'ARRIVED' | 'CANCELLED';
export type TrainType = 'INTERCITY' | 'REGIONAL' | 'SUBURBAN' | 'FREIGHT';
export type TrainStatus = 'AVAILABLE' | 'ASSIGNED' | 'IN_SERVICE' | 'MAINTENANCE';
export type Severity = 'INFO' | 'WARNING' | 'CRITICAL';

export const LINE_STATUSES: LineStatus[] = ['OPEN', 'MAINTENANCE', 'CLOSED'];
export const TRIP_STATUSES: TripStatus[] = ['SCHEDULED', 'DEPARTED', 'ARRIVED', 'CANCELLED'];
export const TRAIN_TYPES: TrainType[] = ['INTERCITY', 'REGIONAL', 'SUBURBAN', 'FREIGHT'];
export const SEVERITIES: Severity[] = ['INFO', 'WARNING', 'CRITICAL'];

export interface Station {
  id: number;
  code: string;
  name: string;
  city: string;
  platforms: number;
  latitude: number | null;
  longitude: number | null;
  active: boolean;
  version: number;
}

export interface Stop {
  order: number;
  stationCode: string;
  distanceKm: number;
}

export interface Line {
  id: number;
  code: string;
  name: string;
  maxSpeedKmh: number;
  electrified: boolean;
  status: LineStatus;
  stationsVerified: boolean;
  lengthKm: number;
  stops: Stop[];
}

export interface Train {
  id: number;
  number: string;
  type: TrainType;
  capacity: number;
  status: TrainStatus;
}

export interface Trip {
  id: number;
  trainNumber: string;
  lineCode: string;
  origin: string;
  destination: string;
  route: string[];
  scheduledDeparture: string;
  actualDeparture: string | null;
  actualArrival: string | null;
  currentStation: string | null;
  delayMinutes: number;
  status: TripStatus;
  cancelReason: string | null;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Notification {
  id: number;
  eventId: string;
  category: 'TRIP' | 'LINE';
  reference: string;
  eventType: string;
  severity: Severity;
  message: string;
  occurredAt: string;
}
