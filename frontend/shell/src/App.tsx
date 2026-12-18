import { lazy, Suspense, useCallback, useState } from 'react';
import Login from './Login';
import { useOrderUpdates } from './useOrderUpdates';
import ErrorBoundary from './ErrorBoundary';

// Loaded at runtime from the remote containers
const MenuPage = lazy(() => import('orders/MenuPage'));
const MyOrdersPage = lazy(() => import('orders/MyOrdersPage'));
const StatsPage = lazy(() => import('stats/StatsPage'));

type Page = 'menu' | 'orders' | 'stats';
const PAGES: { id: Page; label: string }[] = [
  { id: 'menu', label: '🍽️ Menu' },
  { id: 'orders', label: '📦 My orders' },
  { id: 'stats', label: '📊 Stats' },
];

// The session survives a page refresh but not closing the tab
const TOKEN_KEY = 'campuseats.token';
const USER_KEY = 'campuseats.username';

export default function App() {
  const [token, setToken] = useState<string | null>(() => sessionStorage.getItem(TOKEN_KEY));
  const [username, setUsername] = useState(() => sessionStorage.getItem(USER_KEY) ?? '');
  const [page, setPage] = useState<Page>('menu');
  const { lastUpdate, connectCount, connected } = useOrderUpdates(token);

  function login(newToken: string, name: string) {
    sessionStorage.setItem(TOKEN_KEY, newToken);
    sessionStorage.setItem(USER_KEY, name);
    setToken(newToken);
    setUsername(name);
    setPage('menu');
  }

  // Also called by the remotes when the API answers 401 (expired or invalid token)
  const logout = useCallback(() => {
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(USER_KEY);
    setToken(null);
    setUsername('');
  }, []);

  if (!token) return <Login onLogin={login} />;

  const props = { token, lastUpdate, connectCount, onUnauthorized: logout };

  return (
    <>
      <nav className="navbar">
        <div className="navbar-inner">
          <div className="logo">🍔 Campus<span>Eats</span></div>
          <div className="nav-links">
            {PAGES.map((p) => (
              <button key={p.id} className={`nav-link ${page === p.id ? 'active' : ''}`}
                      aria-current={page === p.id ? 'page' : undefined} onClick={() => setPage(p.id)}>
                {p.label}
              </button>
            ))}
          </div>
          <div className="nav-right">
            <span className="live" title={connected ? 'Live updates on' : 'Reconnecting…'}>
              <span className={`live-dot ${connected ? 'on' : ''}`} /> {connected ? 'Live' : 'Offline'}
            </span>
            <span className="user">👤 {username}</span>
            <button className="btn-logout" onClick={logout}>Log out</button>
          </div>
        </div>
      </nav>
      <main className="page">
        <ErrorBoundary key={page}>
          <Suspense fallback={<div className="state"><span className="state-emoji spin">🍳</span>Loading…</div>}>
            {page === 'menu' && <MenuPage {...props} onOrderPlaced={() => setPage('orders')} />}
            {page === 'orders' && <MyOrdersPage {...props} />}
            {page === 'stats' && <StatsPage {...props} />}
          </Suspense>
        </ErrorBoundary>
      </main>
    </>
  );
}
