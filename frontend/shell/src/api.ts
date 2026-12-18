// All API calls go through nginx (http://localhost:8080)
export const API_URL = 'http://localhost:8080';
export const WS_URL = 'ws://localhost:8080/ws';

export async function authRequest(path: 'login' | 'register', username: string, password: string) {
  const res = await fetch(`${API_URL}/api/auth/${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(body.message ?? `Request failed (${res.status})`);
  return body;
}
