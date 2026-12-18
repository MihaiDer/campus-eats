// Props passed in by the shell
export type OrderUpdate = { orderId: number; status: string; changedAt: string };
export type PageProps = {
  token: string;
  lastUpdate: OrderUpdate | null;
  connectCount: number;
  onUnauthorized: () => void;
  onOrderPlaced?: () => void;
};

export type MenuItem = { id: number; name: string; price: number };
export type Order = {
  id: number; status: string; total: number; createdAt: string;
  items: { name: string; quantity: number; unitPrice: number }[];
};
export type Receipt = {
  receiptNumber: string; orderId: number; issuedAt: string; total: number; text: string;
  lines: { name: string; quantity: number; unitPrice: number; lineTotal: number }[];
};

export const API_URL = 'http://localhost:8080';

export const lei = (n: number) => `${Number(n).toFixed(2)} lei`;

export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

/** fetch with the JWT; a 401 logs the user out through the shell */
export async function api<T>(path: string, props: PageProps, init: RequestInit = {}): Promise<T> {
  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, {
      ...init,
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${props.token}` },
    });
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Check your connection.');
  }
  if (res.status === 401) {
    props.onUnauthorized();
    throw new ApiError(401, 'Your session has expired. Please log in again.');
  }
  if (!res.ok) {
    const body = await res.json().catch(() => ({}));
    throw new ApiError(res.status, body.message ?? `Something went wrong (${res.status}).`);
  }
  return res.json();
}

// A friendly emoji and background for each dish, picked from its name
const FOOD: [RegExp, string, string][] = [
  [/pizza/i, '🍕', '#fdeedd'],
  [/burger/i, '🍔', '#fbe9d0'],
  [/salad/i, '🥗', '#e6f0ea'],
  [/soup/i, '🍲', '#fde7e1'],
  [/pasta|spaghetti|carbonara/i, '🍝', '#fff3d6'],
  [/wrap|falafel|kebab/i, '🌯', '#f1ead9'],
  [/pancake/i, '🥞', '#fcefd9'],
  [/lemonade|juice/i, '🍋', '#fbf6cf'],
  [/coffee/i, '☕', '#efe6dd'],
];
export function foodLook(name: string) {
  const hit = FOOD.find(([re]) => re.test(name));
  return { emoji: hit?.[1] ?? '🍽️', background: hit?.[2] ?? '#f3efe7' };
}
