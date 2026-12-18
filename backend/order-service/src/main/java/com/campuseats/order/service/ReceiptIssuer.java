package com.campuseats.order.service;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.campuseats.order.client.ReceiptClient;
import com.campuseats.order.dto.ReceiptRequest;
import com.campuseats.order.dto.ReceiptResponse;
import com.campuseats.order.entity.CustomerOrder;
import com.campuseats.order.entity.Receipt;
import com.campuseats.order.exception.NotFoundException;
import com.campuseats.order.repository.OrderRepository;
import com.campuseats.order.repository.ReceiptRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * Calls receipt-function for a READY order and saves the result.
 * REQUIRES_NEW: it is also called from an AFTER_COMMIT listener, where the order's transaction has
 * already committed, so the receipt needs a transaction of its own.
 */
@Service
public class ReceiptIssuer {

    private final OrderRepository orderRepository;
    private final ReceiptRepository receiptRepository;
    private final ReceiptClient receiptClient;
    private final JsonMapper jsonMapper;

    public ReceiptIssuer(OrderRepository orderRepository, ReceiptRepository receiptRepository,
                         ReceiptClient receiptClient, JsonMapper jsonMapper) {
        this.orderRepository = orderRepository;
        this.receiptRepository = receiptRepository;
        this.receiptClient = receiptClient;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String issue(Long orderId) {
        CustomerOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order " + orderId + " not found"));
        var items = order.getItems().stream()
                .map(i -> new ReceiptRequest.Item(i.getItemName(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        String json = receiptClient.createReceipt(new ReceiptRequest(order.getId(), order.getUsername(), items,
                order.getTotal(), order.getUpdatedAt()));
        ReceiptResponse receipt = jsonMapper.readValue(json, ReceiptResponse.class);
        // saveAndFlush: a second receipt for the same order fails here on the primary key
        receiptRepository.saveAndFlush(new Receipt(orderId, receipt.receiptNumber(), json, Instant.now()));
        return json;
    }
}
