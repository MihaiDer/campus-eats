import { useEffect, useState } from 'react';
import { apiGet, type PageProps } from './types';

type Stats = {
  totalOrders: number;
  ordersByStatus: Record<string, number>;
  popularItems: { name: string; quantity: number }[];
};

export default function StatsPage({ token, lastUpdate, connectCount }: PageProps) {
  const [stats, setStats] = useState<Stats | null>(null);
  const [error, setError] = useState('');

  // Reload on open, after every (re)connect and after every pushed status change.
  // Analytics is updated asynchronously from Kafka, so wait a moment before reloading.
  useEffect(() => {
    const t = setTimeout(() => {
      apiGet<Stats>('/api/stats', token).then((s) => { setStats(s); setError(''); })
        .catch((e) => setError(e.message));
    }, lastUpdate ? 1000 : 0);
    return () => clearTimeout(t);
  }, [token, lastUpdate, connectCount]);

  if (error) return <p className="error">⚠️ {error}</p>;
  if (!stats) return <p>⏳ Loading statistics…</p>;

  return (
    <div>
      <section className="card">
        <h2>📊 Statistics</h2>
        <div className="tiles">
          <div className="tile"><div className="big">{stats.totalOrders}</div>🧮 Total orders</div>
          <div className="tile"><div className="big">{stats.ordersByStatus.PENDING ?? 0}</div>🕒 Pending</div>
          <div className="tile"><div className="big">{stats.ordersByStatus.PREPARING ?? 0}</div>👨‍🍳 Preparing</div>
          <div className="tile"><div className="big">{stats.ordersByStatus.READY ?? 0}</div>✅ Ready</div>
        </div>
      </section>
      <section className="card">
        <h2>🏆 Top items</h2>
        {stats.popularItems.length === 0 ? <p className="muted">No orders yet.</p> : (
          <table>
            <thead><tr><th>Item</th><th>Sold</th></tr></thead>
            <tbody>
              {stats.popularItems.map((i) => <tr key={i.name}><td>{i.name}</td><td>{i.quantity}</td></tr>)}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
