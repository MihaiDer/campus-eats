// Props passed in by the shell
export type OrderUpdate = { orderId: number; status: string; changedAt: string };
export type PageProps = { token: string; lastUpdate: OrderUpdate | null; connectCount: number };

export const API_URL = 'http://localhost:8080';

export const lei = (n: number) => `${Number(n).toFixed(2)} lei`;

export async function apiGet<T>(path: string, token: string): Promise<T> {
  const res = await fetch(`${API_URL}${path}`, { headers: { Authorization: `Bearer ${token}` } });
  if (!res.ok) throw new Error(`Request failed (${res.status})`);
  return res.json();
}
