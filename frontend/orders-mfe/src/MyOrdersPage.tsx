import { useCallback, useEffect, useState } from 'react';
import { api, lei, type Order, type PageProps } from './types';
import ReceiptModal from './ReceiptModal';
import './orders.css';

const STEPS = [
  { status: 'PENDING', label: 'Pending', emoji: '🕒' },
  { status: 'PREPARING', label: 'Preparing', emoji: '👨‍🍳' },
  { status: 'READY', label: 'Ready', emoji: '✅' },
];

function Progress({ status }: { status: string }) {
  const current = STEPS.findIndex((s) => s.status === status);
  return (
    <ol className="progress" aria-label={`Status: ${status}`}>
      {STEPS.map((s, i) => (
        <li key={s.status} className={i < current ? 'done' : i === current ? 'current' : ''}>
          <span className="progress-dot">{i <= current ? s.emoji : i + 1}</span>
          <span className="progress-label">{s.label}</span>
        </li>
      ))}
    </ol>
  );
}

export default function MyOrdersPage(props: PageProps) {
  const { lastUpdate, connectCount } = props;
  const [orders, setOrders] = useState<Order[] | null>(null);
  const [error, setError] = useState('');
  const [receiptFor, setReceiptFor] = useState<number | null>(null);

  const load = useCallback(() => {
    api<Order[]>('/api/orders', props)
      .then((list) => { setOrders(list); setError(''); })
      .catch((e) => setError(e.message));
  }, [props.token]); // eslint-disable-line react-hooks/exhaustive-deps

  // Reload after every (re)connect, because pushes missed while offline are not stored
  useEffect(load, [load, connectCount]);

  // Apply each pushed status change directly (status only moves forward)
  useEffect(() => {
    if (!lastUpdate) return;
    setOrders((list) => {
      if (!list || !list.some((o) => o.id === lastUpdate.orderId)) { load(); return list; }
      return list.map((o) => (o.id === lastUpdate.orderId ? { ...o, status: lastUpdate.status } : o));
    });
  }, [lastUpdate, load]);

  if (!orders) {
    return error ? (
      <div className="state state-error">
        <span className="state-emoji">😕</span>
        <div className="state-title">Your orders could not be loaded</div>
        <p>{error}</p>
        <button className="btn" onClick={load}>Try again</button>
      </div>
    ) : (
      <div className="state"><span className="state-emoji spin">🍳</span>Loading your orders…</div>
    );
  }

  const sorted = [...orders].sort((a, b) => b.id - a.id);

  return (
    <>
      <h1 className="page-title">My orders</h1>
      <p className="page-subtitle">Statuses update live, no need to refresh.</p>
      {error && <div className="alert" style={{ marginBottom: 'var(--space-4)' }}>⚠️ {error}</div>}
      {sorted.length === 0 ? (
        <div className="state">
          <span className="state-emoji">🥡</span>
          <div className="state-title">No orders yet</div>
          <p>When you place an order it will show up here.</p>
        </div>
      ) : (
        <div className="order-list">
          {sorted.map((o) => (
            <article key={o.id} className={`order-card card status-${o.status}`}>
              <header className="order-head">
                <div>
                  <h3>Order #{o.id}</h3>
                  <span className="order-date">{new Date(o.createdAt).toLocaleString('en-GB', { dateStyle: 'medium', timeStyle: 'short' })}</span>
                </div>
                <strong className="order-total">{lei(o.total)}</strong>
              </header>
              <Progress status={o.status} />
              <ul className="order-items">
                {o.items.map((i, idx) => (
                  <li key={idx}><span>{i.quantity}× {i.name}</span><span>{lei(i.quantity * i.unitPrice)}</span></li>
                ))}
              </ul>
              {o.status === 'READY' && (
                <footer className="order-foot">
                  <span className="ready-note">🎉 Ready for pickup!</span>
                  <button className="btn btn-ghost" onClick={() => setReceiptFor(o.id)}>🧾 View receipt</button>
                </footer>
              )}
            </article>
          ))}
        </div>
      )}
      {receiptFor !== null && <ReceiptModal orderId={receiptFor} props={props} onClose={() => setReceiptFor(null)} />}
    </>
  );
}
