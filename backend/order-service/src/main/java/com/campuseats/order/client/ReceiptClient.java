package com.campuseats.order.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.campuseats.order.dto.ReceiptRequest;

/**
 * Invokes receipt-function through the Lambda Runtime Interface Emulator's invoke URL.
 * Timeouts (connect 2 s, read 5 s) come from spring.http.clients.* in application.yml.
 * Returns the receipt JSON as text, exactly as it will be stored.
 */
@Component
public class ReceiptClient {

    static final String INVOKE_PATH = "/2015-03-31/functions/function/invocations";

    private final RestClient restClient;

    public ReceiptClient(RestClient.Builder builder, @Value("${app.receipt-function-url}") String url) {
        this.restClient = builder.baseUrl(url).build();
    }

    public String createReceipt(ReceiptRequest request) {
        return restClient.post().uri(INVOKE_PATH).body(request).retrieve().body(String.class);
    }
}
