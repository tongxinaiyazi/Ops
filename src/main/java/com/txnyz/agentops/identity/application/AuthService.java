package com.txnyz.agentops.identity.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import com.txnyz.agentops.identity.domain.RefreshSession;
import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final String DUMMY_PASSWORD_HASH =
            "$2a$12$MrVrOlxEbhFJ9J32sXyof.4/gjFAJswS11RLbD3j8oIE6Jcox1oM.";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final IdentityRepository identities;
    private final RefreshSessionRepository refreshSessions;
    private final LoginRateLimiter rateLimiter;
    private final AccessTokenService accessTokens;
    private final PasswordEncoder passwordEncoder;
    private final AgentOpsProperties properties;
    private final AuditService auditService;
    private final Clock clock;

    public AuthService(
            IdentityRepository identities,
            RefreshSessionRepository refreshSessions,
            LoginRateLimiter rateLimiter,
            AccessTokenService accessTokens,
            PasswordEncoder passwordEncoder,
            AgentOpsProperties properties,
            AuditService auditService,
            Clock clock) {
        this.identities = identities;
        this.refreshSessions = refreshSessions;
        this.rateLimiter = rateLimiter;
        this.accessTokens = accessTokens;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthResult login(String username, String password, RequestFingerprint fingerprint) {
        String normalized = username.strip().toLowerCase(Locale.ROOT);
        String subjectHash = sha256(normalized);
        try {
            rateLimiter.check(subjectHash, fingerprint.ipHash());
        } catch (ApiException exception) {
            recordAuthenticationFailure("LOGIN_RATE_LIMITED", exception.code());
            throw exception;
        }

        UserIdentity user = identities.findByUsername(normalized).orElse(null);
        String candidateHash = user == null ? DUMMY_PASSWORD_HASH : user.passwordHash();
        boolean matches = passwordEncoder.matches(password, candidateHash);
        if (user == null || !matches || !user.isActive()) {
            recordAuthenticationFailure("LOGIN_FAILED", "INVALID_CREDENTIALS");
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "用户名或密码错误");
        }

        rateLimiter.clear(subjectHash, fingerprint.ipHash());
        Instant now = clock.instant();
        identities.recordSuccessfulLogin(user.id(), now);
        AuthResult result = issueSession(user, UUID.randomUUID().toString(), now, fingerprint);
        auditService.recordSuccess(
                user.toCurrentUser(), "AUTH", "LOGIN_SUCCEEDED", "USER", user.id(), "用户登录成功");
        return result;
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthResult refresh(String rawRefreshToken, RequestFingerprint fingerprint) {
        try {
            return refreshSession(rawRefreshToken, fingerprint);
        } catch (ApiException exception) {
            recordAuthenticationFailure("SESSION_REFRESH_FAILED", exception.code());
            throw exception;
        }
    }

    private AuthResult refreshSession(String rawRefreshToken, RequestFingerprint fingerprint) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw ApiException.unauthorized("REFRESH_TOKEN_INVALID", "登录会话已失效");
        }
        Instant now = clock.instant();
        RefreshSession current = refreshSessions.findByTokenHash(sha256(rawRefreshToken))
                .orElseThrow(() -> ApiException.unauthorized("REFRESH_TOKEN_INVALID", "登录会话已失效"));

        if (current.wasUsedOrRevoked()) {
            refreshSessions.revokeFamily(current.familyId(), "TOKEN_REUSE");
            throw ApiException.unauthorized("REFRESH_TOKEN_REUSED", "检测到会话令牌重复使用，请重新登录");
        }
        if (current.isExpiredAt(now)) {
            refreshSessions.revoke(current.id(), "EXPIRED");
            throw ApiException.unauthorized("REFRESH_TOKEN_EXPIRED", "登录会话已过期");
        }

        UserIdentity user = identities.findById(current.userId()).orElse(null);
        if (user == null || !user.isActive()) {
            refreshSessions.revokeFamily(current.familyId(), "USER_DISABLED");
            throw ApiException.unauthorized("SESSION_REVOKED", "登录会话已撤销");
        }

        AuthResult next = issueSession(user, current.familyId(), now, fingerprint);
        if (!refreshSessions.rotate(current.id(), current.version(), next.refreshSessionId())) {
            refreshSessions.revokeFamily(current.familyId(), "CONCURRENT_REUSE");
            throw ApiException.unauthorized("REFRESH_TOKEN_REUSED", "检测到并发会话刷新，请重新登录");
        }
        auditService.recordSuccess(
                user.toCurrentUser(), "AUTH", "SESSION_REFRESHED", "USER", user.id(), "登录会话已轮换");
        return next;
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshSessions.findByTokenHash(sha256(rawRefreshToken))
                .ifPresent(session -> refreshSessions.revoke(session.id(), "LOGOUT"));
        auditService.recordSystem(
                "AUTH", "LOGOUT_COMPLETED", "SESSION", null,
                AuditOutcome.SUCCESS, null, "退出登录已处理");
    }

    @Transactional(readOnly = true)
    public CurrentUser authenticateAccessToken(String token) {
        AccessTokenService.AccessTokenClaims claims = accessTokens.decode(token);
        UserIdentity user = identities.findById(claims.subject())
                .orElseThrow(() -> ApiException.unauthorized("ACCESS_TOKEN_INVALID", "访问令牌无效"));
        if (!user.isActive() || user.tokenVersion() != claims.tokenVersion()) {
            throw ApiException.unauthorized("ACCESS_TOKEN_REVOKED", "访问令牌已撤销");
        }
        return user.toCurrentUser();
    }

    @Transactional(readOnly = true)
    public UserIdentity profile(String userId) {
        return identities.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "用户不存在"));
    }

    private AuthResult issueSession(
            UserIdentity user, String familyId, Instant now, RequestFingerprint fingerprint) {
        AccessTokenService.IssuedAccessToken accessToken = accessTokens.issue(user.toCurrentUser());
        String rawRefreshToken = randomToken();
        String sessionId = UUID.randomUUID().toString();
        RefreshSession session = new RefreshSession(
                sessionId,
                user.id(),
                familyId,
                sha256(rawRefreshToken),
                null,
                now,
                now.plus(properties.security().refreshTokenTtl()),
                null,
                null,
                0);
        refreshSessions.insert(session, fingerprint.ipHash(), fingerprint.userAgentHash());
        return new AuthResult(
                accessToken.value(), accessToken.expiresAt(), rawRefreshToken, sessionId, user);
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void recordAuthenticationFailure(String action, String errorCode) {
        auditService.recordSystem(
                "AUTH", action, null, null, AuditOutcome.DENIED, errorCode, "认证请求被拒绝");
    }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record RequestFingerprint(String ipHash, String userAgentHash) {

        public static RequestFingerprint from(String remoteAddress, String userAgent) {
            return new RequestFingerprint(
                    sha256(remoteAddress == null ? "unknown" : remoteAddress),
                    sha256(userAgent == null ? "unknown" : userAgent));
        }
    }

    public record AuthResult(
            String accessToken,
            Instant accessTokenExpiresAt,
            String refreshToken,
            String refreshSessionId,
            UserIdentity user) {
    }
}
