import { useEffect, useState } from 'react';
import { api, foodLook, lei, type MenuItem, type PageProps } from './types';
import './orders.css';

export default function MenuPage(props: PageProps) {
  const [menu, setMenu] = useState<MenuItem[] | null>(null);
  const [cart, setCart] = useState<Record<number, number>>({});
  const [error, setError] = useState('');
  const [placing, setPlacing] = useState(false);

  function loadMenu() {
    setError('');
    api<MenuItem[]>('/api/menu', props).then(setMenu).catch((e) => setError(e.message));
  }
  useEffect(loadMenu, [props.token]); // eslint-disable-line react-hooks/exhaustive-deps

  const change = (id: number, delta: number) =>
    setCart((c) => ({ ...c, [id]: Math.max(0, Math.min(20, (c[id] ?? 0) + delta)) }));

  const lines = (menu ?? []).filter((m) => (cart[m.id] ?? 0) > 0).map((m) => ({ item: m, quantity: cart[m.id] }));
  const total = lines.reduce((sum, l) => sum + l.quantity * l.item.price, 0);
  const count = lines.reduce((sum, l) => sum + l.quantity, 0);

  async function placeOrder() {
    setPlacing(true);
    setError('');
    try {
      await api('/api/orders', props, {
        method: 'POST',
        body: JSON.stringify({ items: lines.map((l) => ({ menuItemId: l.item.id, quantity: l.quantity })) }),
      });
      setCart({});
      props.onOrderPlaced?.();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setPlacing(false);
    }
  }

  if (!menu) {
    return error ? (
      <div className="state state-error">
        <span className="state-emoji">😕</span>
        <div className="state-title">The menu could not be loaded</div>
        <p>{error}</p>
        <button className="btn" onClick={loadMenu}>Try again</button>
      </div>
    ) : (
      <div className="state"><span className="state-emoji spin">🍳</span>Loading the menu…</div>
    );
  }

  return (
    <>
      <h1 className="page-title">Today's menu</h1>
      <p className="page-subtitle">Pick your food, we will tell you the moment it is ready.</p>
      <div className="menu-layout">
        <div className="food-grid">
          {menu.length === 0 && (
            <div className="state"><span className="state-emoji">🍽️</span>The kitchen has nothing on the menu right now.</div>
          )}
          {menu.map((m) => {
            const look = foodLook(m.name);
            const qty = cart[m.id] ?? 0;
            return (
              <article key={m.id} className={`food-card card ${qty > 0 ? 'selected' : ''}`}>
                <div className="food-emoji" style={{ background: look.background }}>{look.emoji}</div>
                <div className="food-body">
                  <h3 className="food-name">{m.name}</h3>
                  <div className="food-footer">
                    <span className="food-price">{lei(m.price)}</span>
                    {qty === 0 ? (
                      <button className="btn btn-add" onClick={() => change(m.id, 1)} aria-label={`Add ${m.name}`}>+ Add</button>
                    ) : (
                      <div className="stepper">
                        <button onClick={() => change(m.id, -1)} aria-label={`Remove one ${m.name}`}>−</button>
                        <span>{qty}</span>
                        <button onClick={() => change(m.id, 1)} aria-label={`Add one ${m.name}`}>+</button>
                      </div>
                    )}
                  </div>
                </div>
              </article>
            );
          })}
        </div>

        <aside className="cart card">
          <h2 className="cart-title">🛒 Your order {count > 0 && <span className="badge">{count}</span>}</h2>
          {lines.length === 0 ? (
            <p className="cart-empty">Your cart is empty.<br />Add something tasty from the menu.</p>
          ) : (
            <ul className="cart-lines">
              {lines.map((l) => (
                <li key={l.item.id}>
                  <span className="cart-qty">{l.quantity}×</span>
                  <span className="cart-name">{l.item.name}</span>
                  <span className="cart-price">{lei(l.quantity * l.item.price)}</span>
                </li>
              ))}
            </ul>
          )}
          <div className="cart-total">
            <span>Total</span>
            <strong>{lei(total)}</strong>
          </div>
          {error && <div className="alert">⚠️ {error}</div>}
          <button className="btn btn-block" disabled={lines.length === 0 || placing} onClick={placeOrder}>
            {placing ? 'Placing order…' : 'Place order'}
          </button>
        </aside>
      </div>
    </>
  );
}
