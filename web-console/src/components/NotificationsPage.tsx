import { useState } from 'react';
import { get } from '../api';
import { formatDateTime } from '../format';
import { useLoad } from '../hooks';
import { SEVERITIES, type Notification, type Severity } from '../types';
import { Badge, ErrorBanner, Loading } from './Feedback';

export function NotificationsPage() {
  const [severity, setSeverity] = useState<Severity | ''>('');
  const query = severity ? `?limit=50&severity=${severity}` : '?limit=50';
  const notifications = useLoad(() => get<Notification[]>(`/api/notifications${query}`), [query], 10_000);

  return (
    <section>
      <h2>Notifications</h2>
      <div className="toolbar">
        <label>
          Severity
          <select value={severity} onChange={(e) => setSeverity(e.target.value as Severity | '')}>
            <option value="">all</option>
            {SEVERITIES.map((s) => (
              <option key={s} value={s}>
                {s.toLowerCase()}
              </option>
            ))}
          </select>
        </label>
        <span className="muted">latest 50 · updates every 10 s</span>
      </div>
      <ErrorBanner message={notifications.error} />
      {notifications.loading && !notifications.data && <Loading what="notifications" />}
      <ul className="notifications">
        {notifications.data?.map((n) => (
          <li key={n.id} className={`notification severity-${n.severity.toLowerCase()}`}>
            <Badge value={n.severity} />
            <span className="when">{formatDateTime(n.occurredAt)}</span>
            <span className="what">
              {n.category === 'TRIP' ? `Trip ${n.reference}` : `Line ${n.reference}`} · {n.eventType.toLowerCase()}
            </span>
            <span className="message">{n.message}</span>
          </li>
        ))}
        {notifications.data?.length === 0 && <li className="muted">No notifications.</li>}
      </ul>
    </section>
  );
}
