// Props passed in by the shell
export type OrderUpdate = { orderId: number; status: string; changedAt: string };
export type PageProps = {
  token: string;
  lastUpdate: OrderUpdate | null;
  connectCount: number;
  onUnauthorized: () => void;
};

export const API_URL = 'http://localhost:8080';

/** GET with the JWT; a 401 logs the user out through the shell */
export async function apiGet<T>(path: string, props: PageProps): Promise<T> {
  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, { headers: { Authorization: `Bearer ${props.token}` } });
  } catch {
    throw new Error('Cannot reach the server. Check your connection.');
  }
  if (res.status === 401) {
    props.onUnauthorized();
    throw new Error('Your session has expired. Please log in again.');
  }
  if (!res.ok) throw new Error(`Something went wrong (${res.status}).`);
  return res.json();
}
