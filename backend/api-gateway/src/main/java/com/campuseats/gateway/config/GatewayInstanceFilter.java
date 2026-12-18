package com.campuseats.gateway.config;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Adds "X-Gateway-Instance: <container hostname>" to every response, so we can see which
 * gateway replica nginx chose. Runs before Spring Security, so even 401 responses have it.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayInstanceFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Gateway-Instance";

    private final String instanceName = hostname();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader(HEADER, instanceName);
        chain.doFilter(request, response);
    }

    private static String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName(); // in Docker: the container id
        } catch (UnknownHostException e) {
            return "unknown";
        }
    }
}
