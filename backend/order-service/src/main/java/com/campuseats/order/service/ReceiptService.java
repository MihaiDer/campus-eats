package com.campuseats.order.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.campuseats.order.dto.ReceiptResponse;
import com.campuseats.order.entity.CustomerOrder;
import com.campuseats.order.entity.OrderStatus;
import com.campuseats.order.entity.Receipt;
import com.campuseats.order.exception.NotFoundException;
import com.campuseats.order.exception.ServiceUnavailableException;
import com.campuseats.order.repository.OrderRepository;
import com.campuseats.order.repository.ReceiptRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * GET /orders/{id}/receipt (docs/PLAN.md section 5.5):
 * - not the caller's order → 404; order not READY → 404 "Receipt not ready";
 * - READY with a stored receipt → that receipt;
 * - READY without a receipt (the function failed earlier) → call the function now; if it fails → 503.
 */
@Service
public class ReceiptService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptService.class);

    private final OrderRepository orderRepository;
    private final ReceiptRepository receiptRepository;
    private final ReceiptIssuer receiptIssuer;
    private final JsonMapper jsonMapper;

    public ReceiptService(OrderRepository orderRepository, ReceiptRepository receiptRepository,
                          ReceiptIssuer receiptIssuer, JsonMapper jsonMapper) {
        this.orderRepository = orderRepository;
        this.receiptRepository = receiptRepository;
        this.receiptIssuer = receiptIssuer;
        this.jsonMapper = jsonMapper;
    }

    public ReceiptResponse getReceipt(Long userId, Long orderId) {
        CustomerOrder order = orderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new NotFoundException("Order " + orderId + " not found"));
        if (order.getStatus() != OrderStatus.READY) {
            throw new NotFoundException("Receipt not ready");
        }
        String json = receiptRepository.findById(orderId).map(Receipt::getContent).orElseGet(() -> issueNow(orderId));
        return jsonMapper.readValue(json, ReceiptResponse.class);
    }

    private String issueNow(Long orderId) {
        try {
            return receiptIssuer.issue(orderId);
        } catch (DataIntegrityViolationException e) {
            // another call saved the receipt at the same moment: return that one
            return receiptRepository.findById(orderId).orElseThrow().getContent();
        } catch (RuntimeException e) {
            log.warn("Receipt for order {} could not be created: {}", orderId, e.toString());
            throw new ServiceUnavailableException("Receipt service unavailable, please try again");
        }
    }
}
