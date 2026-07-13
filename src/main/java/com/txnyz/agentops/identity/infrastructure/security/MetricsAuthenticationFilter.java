package com.txnyz.agentops.identity.infrastructure.security;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.txnyz.agentops.shared.config.AgentOpsProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
final class MetricsAuthenticationFilter extends OncePerRequestFilter {

    private static final String PROMETHEUS_PATH = "/actuator/prometheus";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String METRICS_AUTHORITY = "METRICS_READ";

    private final byte[] expectedToken;

    MetricsAuthenticationFilter(AgentOpsProperties properties) {
        expectedToken = properties.security().metricsToken().getBytes(UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !(request.getContextPath() + PROMETHEUS_PATH).equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String authorization = request.getHeader("Authorization");
            if (matchesConfiguredToken(authorization)) {
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        "prometheus", null, List.of(new SimpleGrantedAuthority(METRICS_AUTHORITY))));
                SecurityContextHolder.setContext(context);
            }
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private boolean matchesConfiguredToken(String authorization) {
        if (expectedToken.length == 0
                || authorization == null
                || !authorization.startsWith(BEARER_PREFIX)
                || authorization.length() == BEARER_PREFIX.length()) {
            return false;
        }
        byte[] candidate = authorization.substring(BEARER_PREFIX.length()).getBytes(UTF_8);
        return MessageDigest.isEqual(expectedToken, candidate);
    }
}
