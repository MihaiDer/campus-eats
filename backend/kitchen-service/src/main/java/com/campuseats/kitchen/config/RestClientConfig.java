package com.campuseats.kitchen.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * The builder comes from Spring Boot and already has the JSON converters and the timeouts
 * from application.yml (spring.http.clients.*).
 */
@Configuration
public class RestClientConfig {

    @Bean
    RestClient orderRestClient(RestClient.Builder builder, KitchenProperties properties) {
        return builder.baseUrl(properties.orderServiceUrl()).build();
    }
}
