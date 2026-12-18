import { useEffect, useState } from 'react';
import { Client } from '@stomp/stompjs';
import { WS_URL } from './api';

export type OrderUpdate = { orderId: number; status: string; changedAt: string };

/**
 * One STOMP connection per logged-in user. Returns the latest pushed update and a counter that
 * goes up on every (re)connect, so the pages can reload their data (missed pushes are not stored).
 */
export function useOrderUpdates(token: string | null) {
  const [lastUpdate, setLastUpdate] = useState<OrderUpdate | null>(null);
  const [connectCount, setConnectCount] = useState(0);
  const [connected, setConnected] = useState(false);

  useEffect(() => {
    if (!token) return;
    const client = new Client({
      brokerURL: WS_URL,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 3000,
      onConnect: () => {
        setConnected(true);
        setConnectCount((n) => n + 1);
        client.subscribe('/user/queue/orders', (msg) => setLastUpdate(JSON.parse(msg.body)));
      },
      onWebSocketClose: () => setConnected(false),
    });
    client.activate();
    return () => {
      void client.deactivate();
    };
  }, [token]);

  return { lastUpdate, connectCount, connected };
}
