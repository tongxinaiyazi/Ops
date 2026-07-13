package com.txnyz.agentops.identity.api;

import com.txnyz.agentops.identity.application.AuthService;
import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public final class AuthController {

    private static final String REFRESH_COOKIE = "agentops_refresh";

    private final AuthService authService;
    private final CurrentUserProvider currentUserProvider;
    private final AgentOpsProperties properties;

    public AuthController(
            AuthService authService,
            CurrentUserProvider currentUserProvider,
            AgentOpsProperties properties) {
        this.authService = authService;
        this.currentUserProvider = currentUserProvider;
        this.properties = properties;
    }

    @PostMapping("/login")
    @SecurityRequirements
    public ResponseEntity<SessionResponse> login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        validateOrigin(httpRequest);
        AuthService.AuthResult result = authService.login(
                request.username(), request.password(), fingerprint(httpRequest));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()).toString())
                .body(toResponse(result));
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    public ResponseEntity<SessionResponse> refresh(HttpServletRequest request) {
        validateOrigin(request);
        AuthService.AuthResult result = authService.refresh(refreshToken(request), fingerprint(request));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken()).toString())
                .body(toResponse(result));
    }

    @PostMapping("/logout")
    @SecurityRequirements
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        validateOrigin(request);
        authService.logout(refreshToken(request));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, expiredRefreshCookie().toString())
                .build();
    }

    @GetMapping("/me")
    public UserProfile me() {
        CurrentUser current = currentUserProvider.requireCurrentUser();
        return UserProfile.from(authService.profile(current.id()));
    }

    private SessionResponse toResponse(AuthService.AuthResult result) {
        return new SessionResponse(
                result.accessToken(), result.accessTokenExpiresAt(), UserProfile.from(result.user()));
    }

    private ResponseCookie refreshCookie(String value) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.security().secureCookie())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(properties.security().refreshTokenTtl())
                .build();
    }

    private ResponseCookie expiredRefreshCookie() {
        return ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(properties.security().secureCookie())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
    }

    private void validateOrigin(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null && !origin.equals(properties.security().allowedOrigin())) {
            throw ApiException.forbidden("ORIGIN_NOT_ALLOWED", "请求来源不受信任");
        }
    }

    private static AuthService.RequestFingerprint fingerprint(HttpServletRequest request) {
        return AuthService.RequestFingerprint.from(
                request.getRemoteAddr(), request.getHeader(HttpHeaders.USER_AGENT));
    }

    private static String refreshToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        return Arrays.stream(cookies)
                .filter(cookie -> REFRESH_COOKIE.equals(cookie.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }

    public record LoginRequest(
            @NotBlank @Size(max = 64) String username,
            @NotBlank @Size(min = 8, max = 128) String password) {
    }

    public record SessionResponse(String accessToken, Instant expiresAt, UserProfile user) {
    }

    public record UserProfile(
            String id,
            String username,
            String displayName,
            String departmentId,
            String departmentName,
            Set<String> roles,
            Set<String> permissions) {

        static UserProfile from(UserIdentity user) {
            return new UserProfile(
                    user.id(),
                    user.username(),
                    user.displayName(),
                    user.departmentId(),
                    user.departmentName(),
                    user.roles(),
                    user.permissions());
        }
    }
}
