package com.txnyz.agentops.identity.infrastructure.security;

import com.txnyz.agentops.identity.application.AuthService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserAuthenticationToken;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
final class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final AuthService authService;
    private final SecurityProblemWriter problemWriter;

    JwtAuthenticationFilter(AuthService authService, SecurityProblemWriter problemWriter) {
        this.authService = authService;
        this.problemWriter = problemWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return (request.getContextPath() + "/actuator/prometheus").equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || authorization.isBlank()) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!authorization.startsWith("Bearer ") || authorization.length() <= 7) {
            problemWriter.write(response, 401, "Unauthorized", "ACCESS_TOKEN_INVALID", "访问令牌格式无效");
            return;
        }
        try {
            CurrentUser currentUser = authService.authenticateAccessToken(authorization.substring(7));
            CurrentUserAuthenticationToken authentication =
                    new CurrentUserAuthenticationToken(currentUser, authorities(currentUser));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filterChain.doFilter(request, response);
        } catch (ApiException exception) {
            SecurityContextHolder.clearContext();
            problemWriter.write(
                    response,
                    exception.status().value(),
                    exception.status().getReasonPhrase(),
                    exception.code(),
                    exception.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static List<GrantedAuthority> authorities(CurrentUser currentUser) {
        List<GrantedAuthority> result = new ArrayList<>();
        currentUser.roles().forEach(role -> result.add(new SimpleGrantedAuthority("ROLE_" + role)));
        currentUser.permissions().forEach(permission -> result.add(new SimpleGrantedAuthority(permission)));
        return result;
    }
}
