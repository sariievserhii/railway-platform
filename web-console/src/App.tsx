import { useEffect, useState } from 'react';
import { signOut } from './auth';
import { NetworkPage } from './components/NetworkPage';
import { NotificationsPage } from './components/NotificationsPage';
import { StationsPage } from './components/StationsPage';
import { TripsPage } from './components/TripsPage';
import { permissionsFor, type Identity } from './permissions';

const TABS = [
  { id: 'network', label: 'Network' },
  { id: 'stations', label: 'Stations' },
  { id: 'trips', label: 'Trips' },
  { id: 'notifications', label: 'Notifications' },
] as const;
type TabId = (typeof TABS)[number]['id'];

function tabFromHash(): TabId {
  const id = window.location.hash.slice(1);
  return TABS.some((t) => t.id === id) ? (id as TabId) : 'network';
}

export function App({ identity }: { identity: Identity }) {
  const [tab, setTab] = useState<TabId>(tabFromHash);
  const permissions = permissionsFor(identity.roles);

  // the tab lives in the URL (#trips), so reload and the back button keep it
  useEffect(() => {
    const onHashChange = () => setTab(tabFromHash());
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  return (
    <div className="app">
      <header className="topbar">
        <h1>Railway Console</h1>
        <nav aria-label="Sections">
          {TABS.map((t) => (
            <a key={t.id} href={`#${t.id}`} className={t.id === tab ? 'active' : undefined} aria-current={t.id === tab ? 'page' : undefined}>
              {t.label}
            </a>
          ))}
        </nav>
        <div className="user">
          <span className="username">{identity.username}</span>
          {identity.roles.map((r) => (
            <span key={r} className="role">
              {r.toLowerCase()}
            </span>
          ))}
          <button type="button" onClick={() => void signOut()}>
            Sign out
          </button>
        </div>
      </header>
      <main>
        {tab === 'network' && <NetworkPage permissions={permissions} />}
        {tab === 'stations' && <StationsPage permissions={permissions} />}
        {tab === 'trips' && <TripsPage permissions={permissions} />}
        {tab === 'notifications' && <NotificationsPage />}
      </main>
    </div>
  );
}
