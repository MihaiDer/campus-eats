import { useEffect, useState } from 'react';
import { api, lei, type PageProps, type Receipt } from './types';

type Props = { orderId: number; props: PageProps; onClose: () => void };

export default function ReceiptModal({ orderId, props, onClose }: Props) {
  const [receipt, setReceipt] = useState<Receipt | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    api<Receipt>(`/api/orders/${orderId}/receipt`, props).then(setReceipt).catch(() => setFailed(true));
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [orderId]); // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" role="dialog" aria-modal="true" aria-label="Receipt" onClick={(e) => e.stopPropagation()}>
        <button className="modal-close" onClick={onClose} aria-label="Close">×</button>
        {failed ? (
          <div className="paper">
            <div className="paper-center">🧾<br /><strong>Receipt not available yet.</strong><br />Try again in a moment.</div>
          </div>
        ) : !receipt ? (
          <div className="paper"><div className="paper-center"><span className="spin">🧾</span><br />Printing your receipt…</div></div>
        ) : (
          <div className="paper">
            <div className="paper-center">
              <div className="paper-logo">🍔 CAMPUSEATS</div>
              <div>Campus canteen</div>
            </div>
            <div className="paper-rule" />
            <div className="paper-row"><span>Receipt</span><span>{receipt.receiptNumber}</span></div>
            <div className="paper-row"><span>Order</span><span>#{receipt.orderId}</span></div>
            <div className="paper-row">
              <span>Date</span>
              <span>{new Date(receipt.issuedAt).toLocaleString('en-GB', { dateStyle: 'short', timeStyle: 'short' })}</span>
            </div>
            <div className="paper-rule" />
            {receipt.lines.map((l, i) => (
              <div key={i} className="paper-line">
                <div className="paper-row"><span>{l.name}</span><span>{lei(l.lineTotal)}</span></div>
                <div className="paper-sub">{l.quantity} × {lei(l.unitPrice)}</div>
              </div>
            ))}
            <div className="paper-rule" />
            <div className="paper-row paper-total"><span>TOTAL</span><span>{lei(receipt.total)}</span></div>
            <div className="paper-rule" />
            <div className="paper-center paper-thanks">Thank you and enjoy your meal! 😋</div>
          </div>
        )}
      </div>
    </div>
  );
}
