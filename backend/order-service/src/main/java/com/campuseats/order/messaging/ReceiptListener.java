package com.campuseats.order.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.campuseats.order.entity.OrderStatus;
import com.campuseats.order.service.OrderStatusChangedEvent;
import com.campuseats.order.service.ReceiptIssuer;

/**
 * When the READY status has committed, asks receipt-function for the receipt and stores it.
 * If the function is down or slow, the order simply stays READY without a receipt;
 * GET /orders/{id}/receipt tries again later.
 */
@Component
public class ReceiptListener {

    private static final Logger log = LoggerFactory.getLogger(ReceiptListener.class);

    private final ReceiptIssuer receiptIssuer;

    public ReceiptListener(ReceiptIssuer receiptIssuer) {
        this.receiptIssuer = receiptIssuer;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStatusChanged(OrderStatusChangedEvent event) {
        if (event.status() != OrderStatus.READY) {
            return;
        }
        try {
            receiptIssuer.issue(event.orderId());
            log.info("Receipt saved for order {}", event.orderId());
        } catch (RuntimeException e) {
            log.warn("Receipt for order {} not created now (will be retried on GET): {}", event.orderId(), e.toString());
        }
    }
}
