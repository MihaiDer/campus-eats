import { useCallback, useEffect, useState } from 'react';
import { apiGet, type PageProps } from './types';
import './stats.css';

type Stats = {
  totalOrders: number;
  ordersByStatus: Record<string, number>;
  popularItems: { name: string; quantity: number }[];
};

const TILES = [
  { key: 'PENDING', label: 'Pending', emoji: '🕒' },
  { key: 'PREPARING', label: 'Preparing', emoji: '👨‍🍳' },
  { key: 'READY', label: 'Ready', emoji: '✅' },
];

export default function StatsPage(props: PageProps) {
  const { lastUpdate, connectCount } = props;
  const [stats, setStats] = useState<Stats | null>(null);
  const [error, setError] = useState('');

  const load = useCallback(() => {
    apiGet<Stats>('/api/stats', props).then((s) => { setStats(s); setError(''); }).catch((e) => setError(e.message));
  }, [props.token]); // eslint-disable-line react-hooks/exhaustive-deps

  // Reload on open, after every (re)connect and after every pushed status change.
  // Analytics is updated asynchronously from Kafka, so wait a moment after a push.
  useEffect(() => {
    const t = setTimeout(load, lastUpdate ? 1000 : 0);
    return () => clearTimeout(t);
  }, [load, lastUpdate, connectCount]);

  if (!stats) {
    return error ? (
      <div className="state state-error">
        <span className="state-emoji">😕</span>
        <div className="state-title">Statistics could not be loaded</div>
        <p>{error}</p>
        <button className="btn" onClick={load}>Try again</button>
      </div>
    ) : (
      <div className="state"><span className="state-emoji spin">📊</span>Crunching the numbers…</div>
    );
  }

  const max = Math.max(1, ...stats.popularItems.map((i) => i.quantity));

  return (
    <>
      <h1 className="page-title">Statistics</h1>
      <p className="page-subtitle">All orders on campus, updated live.</p>

      <div className="stat-tiles">
        <div className="stat-tile card stat-total">
          <span className="stat-emoji">🧮</span>
          <span className="stat-number">{stats.totalOrders}</span>
          <span className="stat-label">Total orders</span>
        </div>
        {TILES.map((t) => (
          <div key={t.key} className={`stat-tile card stat-${t.key}`}>
            <span className="stat-emoji">{t.emoji}</span>
            <span className="stat-number">{stats.ordersByStatus[t.key] ?? 0}</span>
            <span className="stat-label">{t.label}</span>
          </div>
        ))}
      </div>

      <section className="card top-items">
        <h2>🏆 Top 5 items</h2>
        {stats.popularItems.length === 0 ? (
          <div className="state"><span className="state-emoji">🍽️</span>No orders yet, so no favourites either.</div>
        ) : (
          <ol className="bars">
            {stats.popularItems.slice(0, 5).map((i, idx) => (
              <li key={i.name}>
                <span className="bar-rank">{idx + 1}</span>
                <span className="bar-name">{i.name}</span>
                <span className="bar-track">
                  <span className="bar-fill" style={{ width: `${(i.quantity / max) * 100}%` }} />
                </span>
                <span className="bar-value">{i.quantity} sold</span>
              </li>
            ))}
          </ol>
        )}
      </section>
    </>
  );
}
