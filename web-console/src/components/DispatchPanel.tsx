import { useState, type FormEvent } from 'react';
import { errorText, get, post } from '../api';
import { byLineCode, inOneHourLocal, type StationNames } from '../format';
import { useLoad } from '../hooks';
import { TRAIN_TYPES, type Line, type Train, type TrainType, type Trip } from '../types';

/** Dispatcher tools: register a train, schedule a trip for an available train on an open line. */
export function DispatchPanel({ lines, names, onScheduled }: { lines: readonly Line[]; names: StationNames; onScheduled: () => void }) {
  const trains = useLoad(() => get<Train[]>('/api/trains?status=AVAILABLE'), []);
  return (
    <div className="panels">
      <RegisterTrain onRegistered={trains.reload} />
      <ScheduleTrip
        trains={trains.data ?? []}
        lines={lines}
        names={names}
        onScheduled={() => {
          trains.reload();
          onScheduled();
        }}
      />
    </div>
  );
}

function RegisterTrain({ onRegistered }: { onRegistered: () => void }) {
  const [number, setNumber] = useState('');
  const [type, setType] = useState<TrainType>('INTERCITY');
  const [capacity, setCapacity] = useState('400');
  const [message, setMessage] = useState<{ ok: boolean; text: string }>();
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setMessage(undefined);
    try {
      const train = await post<Train>('/api/trains', { number: number.trim().toUpperCase(), type, capacity: Number(capacity) });
      setMessage({ ok: true, text: `Train ${train.number} registered.` });
      setNumber('');
      onRegistered();
    } catch (err) {
      setMessage({ ok: false, text: errorText(err) });
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="panel" onSubmit={submit}>
      <h3>Register a train</h3>
      <label>
        Number
        {/* browsers compile `pattern` in the strict regex "v" mode: a literal "-" in a class must be escaped */}
        <input required pattern="[A-Za-z0-9\-]{1,16}" value={number} onChange={(e) => setNumber(e.target.value)} placeholder="e.g. IC-145" />
      </label>
      <label>
        Type
        <select value={type} onChange={(e) => setType(e.target.value as TrainType)}>
          {TRAIN_TYPES.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
      </label>
      <label>
        Capacity
        <input type="number" min={0} max={2000} required value={capacity} onChange={(e) => setCapacity(e.target.value)} />
      </label>
      <button type="submit" disabled={busy}>
        Register
      </button>
      {message && <p className={message.ok ? 'ok-text' : 'error-text'}>{message.text}</p>}
    </form>
  );
}

function ScheduleTrip({ trains, lines, names, onScheduled }: { trains: readonly Train[]; lines: readonly Line[]; names: StationNames; onScheduled: () => void }) {
  const openLines = lines.filter((l) => l.status === 'OPEN').sort(byLineCode);
  const [train, setTrain] = useState('');
  const [line, setLine] = useState('');
  const [departure, setDeparture] = useState(inOneHourLocal());
  const [reverse, setReverse] = useState(false);
  const [message, setMessage] = useState<{ ok: boolean; text: string }>();
  const [busy, setBusy] = useState(false);

  const chosenTrain = train || trains[0]?.number || '';
  const chosenLine = line || openLines[0]?.code || '';

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setMessage(undefined);
    try {
      const trip = await post<Trip>('/api/trips', {
        trainNumber: chosenTrain,
        lineCode: chosenLine,
        scheduledDeparture: new Date(departure).toISOString(),
        reverse,
      });
      setMessage({ ok: true, text: `Trip #${trip.id} scheduled: ${names(trip.origin)} → ${names(trip.destination)}.` });
      setTrain('');
      onScheduled();
    } catch (err) {
      setMessage({ ok: false, text: errorText(err) });
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="panel" onSubmit={submit}>
      <h3>Schedule a trip</h3>
      <label>
        Train (available)
        <select value={chosenTrain} onChange={(e) => setTrain(e.target.value)} required>
          {trains.length === 0 && <option value="">no available train</option>}
          {trains.map((t) => (
            <option key={t.number} value={t.number}>
              {t.number} · {t.type.toLowerCase()} · {t.capacity} seats
            </option>
          ))}
        </select>
      </label>
      <label>
        Line (open)
        <select value={chosenLine} onChange={(e) => setLine(e.target.value)} required>
          {openLines.map((l) => (
            <option key={l.code} value={l.code}>
              {l.code} · {l.name}
            </option>
          ))}
        </select>
      </label>
      <label>
        Departure
        <input type="datetime-local" required value={departure} onChange={(e) => setDeparture(e.target.value)} />
      </label>
      <label className="checkbox">
        <input type="checkbox" checked={reverse} onChange={(e) => setReverse(e.target.checked)} />
        opposite direction
      </label>
      <button type="submit" disabled={busy || !chosenTrain || !chosenLine}>
        Schedule
      </button>
      {message && <p className={message.ok ? 'ok-text' : 'error-text'}>{message.text}</p>}
    </form>
  );
}
