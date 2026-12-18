package com.campuseats.receipt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AWS Lambda handler (handler string: com.campuseats.receipt.ReceiptHandler::handleRequest).
 *
 * Input (docs/PLAN.md section 5.5): {orderId, username, items: [{name, quantity, unitPrice}], total, readyAt}
 * Output: {receiptNumber, orderId, issuedAt, lines: [{name, quantity, unitPrice, lineTotal}], total, text}
 *
 * The receipt number is derived from the order id, so calling the function twice for the same
 * order gives the same number (no duplicate receipts).
 */
public class ReceiptHandler {

    public Map<String, Object> handleRequest(Map<String, Object> input) {
        long orderId = ((Number) input.get("orderId")).longValue();
        String username = String.valueOf(input.get("username"));
        String readyAt = String.valueOf(input.get("readyAt"));
        int year = Instant.parse(readyAt).atZone(ZoneOffset.UTC).getYear();
        String receiptNumber = "CE-%d-%06d".formatted(year, orderId);

        List<Map<String, Object>> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        StringBuilder text = new StringBuilder("CampusEats receipt " + receiptNumber + "\n")
                .append("Customer: ").append(username).append("\n");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) input.get("items");
        for (Map<String, Object> item : items) {
            String name = String.valueOf(item.get("name"));
            int quantity = ((Number) item.get("quantity")).intValue();
            BigDecimal unitPrice = new BigDecimal(String.valueOf(item.get("unitPrice")));
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
            total = total.add(lineTotal);

            Map<String, Object> line = new LinkedHashMap<>();
            line.put("name", name);
            line.put("quantity", quantity);
            line.put("unitPrice", unitPrice);
            line.put("lineTotal", lineTotal);
            lines.add(line);
            text.append("%dx %s @ %s = %s%n".formatted(quantity, name, unitPrice, lineTotal));
        }
        text.append("Total: ").append(total);

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("receiptNumber", receiptNumber);
        receipt.put("orderId", orderId);
        receipt.put("issuedAt", readyAt);
        receipt.put("lines", lines);
        receipt.put("total", total);
        receipt.put("text", text.toString());
        return receipt;
    }
}
