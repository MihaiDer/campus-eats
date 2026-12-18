package com.campuseats.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * One RestClient per internal service. The builder comes from Spring Boot and already has
 * the JSON converters and the timeouts from application.yml (spring.http.clients.*).
 */
@Configuration
public class RestClientConfig {

    @Bean
    RestClient authRestClient(RestClient.Builder builder, GatewayProperties properties) {
        return builder.baseUrl(properties.services().authUrl()).build();
    }

    @Bean
    RestClient orderRestClient(RestClient.Builder builder, GatewayProperties properties) {
        return builder.baseUrl(properties.services().orderUrl()).build();
    }

    @Bean
    RestClient analyticsRestClient(RestClient.Builder builder, GatewayProperties properties) {
        return builder.baseUrl(properties.services().analyticsUrl()).build();
    }
}
