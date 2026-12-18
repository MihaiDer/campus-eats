import { useCallback, useEffect, useState } from 'react';
import { API_URL, apiGet, lei, type PageProps } from './types';

type MenuItem = { id: number; name: string; price: number };
type Order = {
  id: number; status: string; total: number; createdAt: string;
  items: { name: string; quantity: number; unitPrice: number }[];
};
type Receipt = { receiptNumber: string; text: string; total: number };

const STATUS_EMOJI: Record<string, string> = { PENDING: '🕒', PREPARING: '👨‍🍳', READY: '✅' };

export default function OrdersPage({ token, lastUpdate, connectCount }: PageProps) {
  const [menu, setMenu] = useState<MenuItem[]>([]);
  const [cart, setCart] = useState<Record<number, number>>({});
  const [orders, setOrders] = useState<Order[]>([]);
  const [receipts, setReceipts] = useState<Record<number, Receipt | string>>({});
  const [error, setError] = useState('');

  const loadOrders = useCallback(() => {
    apiGet<Order[]>('/api/orders', token).then(setOrders).catch((e) => setError(e.message));
  }, [token]);

  useEffect(() => {
    apiGet<MenuItem[]>('/api/menu', token).then(setMenu).catch((e) => setError(e.message));
  }, [token]);

  // Reload after every (re)connect; apply each pushed status change directly
  useEffect(loadOrders, [loadOrders, connectCount]);
  useEffect(() => {
    if (!lastUpdate) return;
    setOrders((list) => {
      const known = list.some((o) => o.id === lastUpdate.orderId);
      if (!known) { loadOrders(); return list; }
      return list.map((o) => (o.id === lastUpdate.orderId ? { ...o, status: lastUpdate.status } : o));
    });
  }, [lastUpdate, loadOrders]);

  const change = (id: number, delta: number) =>
    setCart((c) => ({ ...c, [id]: Math.max(0, (c[id] ?? 0) + delta) }));

  const cartItems = Object.entries(cart).filter(([, q]) => q > 0)
    .map(([id, quantity]) => ({ menuItemId: Number(id), quantity }));
  const cartTotal = cartItems.reduce(
    (sum, i) => sum + i.quantity * (menu.find((m) => m.id === i.menuItemId)?.price ?? 0), 0);

  async function placeOrder() {
    setError('');
    const res = await fetch(`${API_URL}/api/orders`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
      body: JSON.stringify({ items: cartItems }),
    });
    if (!res.ok) { setError(`Could not place the order (${res.status})`); return; }
    setCart({});
    loadOrders();
  }

  async function showReceipt(orderId: number) {
    try {
      const receipt = await apiGet<Receipt>(`/api/orders/${orderId}/receipt`, token);
      setReceipts((r) => ({ ...r, [orderId]: receipt }));
    } catch {
      setReceipts((r) => ({ ...r, [orderId]: '🧾 Receipt not available yet. Try again in a moment.' }));
    }
  }

  return (
    <div>
      {error && <p className="error">⚠️ {error}</p>}

      <section className="card">
        <h2>🍽️ Menu</h2>
        <div className="menu">
          {menu.map((m) => (
            <div key={m.id} className="menu-item">
              <strong>{m.name}</strong>
              <span>{lei(m.price)}</span>
              <div className="qty">
                <button onClick={() => change(m.id, -1)}>−</button>
                <span>{cart[m.id] ?? 0}</span>
                <button onClick={() => change(m.id, 1)}>+</button>
              </div>
            </div>
          ))}
        </div>
        <p>
          🛒 Total: <strong>{lei(cartTotal)}</strong>{' '}
          <button disabled={cartItems.length === 0} onClick={placeOrder}>Place order</button>
        </p>
      </section>

      <section className="card">
        <h2>📦 My orders</h2>
        {orders.length === 0 && <p className="muted">No orders yet.</p>}
        {orders.length > 0 && (
          <table>
            <thead><tr><th>#</th><th>Items</th><th>Total</th><th>Status</th><th /></tr></thead>
            <tbody>
              {[...orders].sort((a, b) => b.id - a.id).map((o) => (
                <tr key={o.id}>
                  <td>{o.id}</td>
                  <td>
                    {o.items.map((i) => `${i.quantity}× ${i.name}`).join(', ')}
                    {receipts[o.id] && (
                      <div className="receipt">
                        {typeof receipts[o.id] === 'string'
                          ? (receipts[o.id] as string)
                          : (receipts[o.id] as Receipt).text}
                      </div>
                    )}
                  </td>
                  <td>{lei(o.total)}</td>
                  <td><span className={`status ${o.status}`}>{STATUS_EMOJI[o.status] ?? ''} {o.status}</span></td>
                  <td>{o.status === 'READY' && <button onClick={() => showReceipt(o.id)}>🧾 Receipt</button>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
  );
}
