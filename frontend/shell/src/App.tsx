import { lazy, Suspense, useState } from 'react';
import Login from './Login';
import { useOrderUpdates } from './useOrderUpdates';
import ErrorBoundary from './ErrorBoundary';

// Loaded at runtime from the remote containers
const OrdersHello = lazy(() => import('orders/Hello'));
const StatsHello = lazy(() => import('stats/Hello'));
const OrdersPage = lazy(() => import('orders/OrdersPage'));
const StatsPage = lazy(() => import('stats/StatsPage'));

type Page = 'orders' | 'stats';

export default function App() {
  // The JWT lives only in memory: a page reload logs the user out
  const [token, setToken] = useState<string | null>(null);
  const [username, setUsername] = useState('');
  const [page, setPage] = useState<Page>('orders');
  const { lastUpdate, connectCount, connected } = useOrderUpdates(token);

  function logout() {
    setToken(null);
    setUsername('');
  }

  return (
    <>
      <nav className="navbar">
        <span className="brand">🍔 CampusEats</span>
        {token && (
          <>
            <button className={page === 'orders' ? 'active' : ''} onClick={() => setPage('orders')}>🍽️ Orders</button>
            <button className={page === 'stats' ? 'active' : ''} onClick={() => setPage('stats')}>📊 Stats</button>
            <span className="spacer" />
            <span title="Live updates">{connected ? '🟢 live' : '⚪ offline'}</span>
            <span>👤 {username}</span>
            <button onClick={logout}>🚪 Log out</button>
          </>
        )}
      </nav>
      <main>
        {!token ? (
          <Login onLogin={(t, u) => { setToken(t); setUsername(u); }} />
        ) : (
          <ErrorBoundary>
            <Suspense fallback={<p>⏳ Loading…</p>}>
              <div className="remotes-check">
                <OrdersHello />
                <StatsHello />
              </div>
              {page === 'orders' ? (
                <OrdersPage token={token} lastUpdate={lastUpdate} connectCount={connectCount} />
              ) : (
                <StatsPage token={token} lastUpdate={lastUpdate} connectCount={connectCount} />
              )}
            </Suspense>
          </ErrorBoundary>
        )}
      </main>
    </>
  );
}
