package com.txnyz.agentops.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import com.txnyz.agentops.identity.domain.RefreshSession;
import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.identity.domain.UserStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-12T00:00:00Z");
    private static final AuthService.RequestFingerprint FINGERPRINT =
            new AuthService.RequestFingerprint("ip-hash", "agent-hash");
    private static final UserIdentity USER = user(UserStatus.ACTIVE, 3);

    @Mock
    private IdentityRepository identities;
    @Mock
    private RefreshSessionRepository refreshSessions;
    @Mock
    private LoginRateLimiter rateLimiter;
    @Mock
    private AccessTokenService accessTokens;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuditService auditService;

    private AuthService service;

    @BeforeEach
    void setUp() {
        AgentOpsProperties properties = new AgentOpsProperties(
                new AgentOpsProperties.Security(
                        "agentops", "01234567890123456789012345678901",
                        "", Duration.ofMinutes(15), Duration.ofDays(7), "http://localhost:5173", false),
                new AgentOpsProperties.Agent(false, 6, Duration.ofSeconds(120), Duration.ofMinutes(15)),
                new AgentOpsProperties.Rag(
                        false, 6, 0.62, "fake", 384, "test", Duration.ofSeconds(5)));
        service = new AuthService(
                identities,
                refreshSessions,
                rateLimiter,
                accessTokens,
                passwordEncoder,
                properties,
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void successfulLoginNormalizesIdentityAndPersistsOnlyARefreshTokenHash() {
        when(identities.findByUsername("employee")).thenReturn(Optional.of(USER));
        when(passwordEncoder.matches("Correct@123", USER.passwordHash())).thenReturn(true);
        when(accessTokens.issue(USER.toCurrentUser())).thenReturn(
                new AccessTokenService.IssuedAccessToken("access-token", NOW.plusSeconds(900)));

        AuthService.AuthResult result = service.login("  Employee  ", "Correct@123", FINGERPRINT);

        assertThat(result.accessToken()).isEqualTo("access-token");
        assertThat(result.refreshToken()).isNotBlank().doesNotContain("=");
        verify(rateLimiter).check(AuthService.sha256("employee"), "ip-hash");
        verify(rateLimiter).clear(AuthService.sha256("employee"), "ip-hash");
        verify(identities).recordSuccessfulLogin(USER.id(), NOW);
        ArgumentCaptor<RefreshSession> sessionCaptor = ArgumentCaptor.forClass(RefreshSession.class);
        verify(refreshSessions).insert(sessionCaptor.capture(), org.mockito.ArgumentMatchers.eq("ip-hash"),
                org.mockito.ArgumentMatchers.eq("agent-hash"));
        RefreshSession session = sessionCaptor.getValue();
        assertThat(session.tokenHash()).isEqualTo(AuthService.sha256(result.refreshToken()));
        assertThat(session.tokenHash()).doesNotContain(result.refreshToken());
        assertThat(session.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        verify(auditService).recordSuccess(
                USER.toCurrentUser(), "AUTH", "LOGIN_SUCCEEDED", "USER", USER.id(), "用户登录成功");
    }

    @Test
    void unknownUsernameStillChecksTheDummyHashAndReturnsOneGenericError() {
        when(identities.findByUsername("missing")).thenReturn(Optional.empty());
        when(passwordEncoder.matches(org.mockito.ArgumentMatchers.eq("Wrong@123"), anyString()))
                .thenReturn(false);

        assertThatThrownBy(() -> service.login("missing", "Wrong@123", FINGERPRINT))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(401);
                    assertThat(exception.code()).isEqualTo("INVALID_CREDENTIALS");
                });
        verify(passwordEncoder).matches(org.mockito.ArgumentMatchers.eq("Wrong@123"), anyString());
        verify(refreshSessions, never()).insert(any(), anyString(), anyString());
        verify(auditService).recordSystem(
                "AUTH", "LOGIN_FAILED", null, null, AuditOutcome.DENIED,
                "INVALID_CREDENTIALS", "认证请求被拒绝");
    }

    @Test
    void disabledUserCannotLoginEvenWithTheCorrectPassword() {
        UserIdentity disabled = user(UserStatus.DISABLED, 3);
        when(identities.findByUsername("employee")).thenReturn(Optional.of(disabled));
        when(passwordEncoder.matches("Correct@123", disabled.passwordHash())).thenReturn(true);

        assertThatThrownBy(() -> service.login("employee", "Correct@123", FINGERPRINT))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("INVALID_CREDENTIALS"));
        verify(accessTokens, never()).issue(any());
    }

    @Test
    void rateLimitFailureIsAuditedAndStopsCredentialLookup() {
        ApiException limited = ApiException.tooManyRequests("LOGIN_RATE_LIMITED", "请稍后再试");
        org.mockito.Mockito.doThrow(limited)
                .when(rateLimiter).check(AuthService.sha256("employee"), "ip-hash");

        assertThatThrownBy(() -> service.login("employee", "Correct@123", FINGERPRINT))
                .isSameAs(limited);
        verifyNoInteractions(identities);
        verify(auditService).recordSystem(
                "AUTH", "LOGIN_RATE_LIMITED", null, null, AuditOutcome.DENIED,
                "LOGIN_RATE_LIMITED", "认证请求被拒绝");
    }

    @Test
    void refreshRotatesTheSessionAndPreservesItsFamily() {
        RefreshSession current = session(null, null, NOW.plusSeconds(60), 2);
        when(refreshSessions.findByTokenHash(AuthService.sha256("refresh-token")))
                .thenReturn(Optional.of(current));
        when(identities.findById(USER.id())).thenReturn(Optional.of(USER));
        when(accessTokens.issue(USER.toCurrentUser())).thenReturn(
                new AccessTokenService.IssuedAccessToken("next-access", NOW.plusSeconds(900)));
        when(refreshSessions.rotate(
                        org.mockito.ArgumentMatchers.eq(current.id()),
                        org.mockito.ArgumentMatchers.eq(2L),
                        anyString()))
                .thenReturn(true);

        AuthService.AuthResult result = service.refresh("refresh-token", FINGERPRINT);

        assertThat(result.accessToken()).isEqualTo("next-access");
        ArgumentCaptor<RefreshSession> nextCaptor = ArgumentCaptor.forClass(RefreshSession.class);
        verify(refreshSessions).insert(nextCaptor.capture(), org.mockito.ArgumentMatchers.eq("ip-hash"),
                org.mockito.ArgumentMatchers.eq("agent-hash"));
        assertThat(nextCaptor.getValue().familyId()).isEqualTo(current.familyId());
        verify(refreshSessions).rotate(current.id(), current.version(), result.refreshSessionId());
        verify(auditService).recordSuccess(
                USER.toCurrentUser(), "AUTH", "SESSION_REFRESHED", "USER", USER.id(), "登录会话已轮换");
    }

    @Test
    void reusedRefreshTokenRevokesTheWholeFamily() {
        RefreshSession reused = session("replacement", null, NOW.plusSeconds(60), 2);
        when(refreshSessions.findByTokenHash(AuthService.sha256("refresh-token")))
                .thenReturn(Optional.of(reused));

        assertThatThrownBy(() -> service.refresh("refresh-token", FINGERPRINT))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("REFRESH_TOKEN_REUSED"));
        verify(refreshSessions).revokeFamily(reused.familyId(), "TOKEN_REUSE");
        verifyNoInteractions(accessTokens);
    }

    @Test
    void expiredRefreshTokenIsRevokedBeforeUserLookup() {
        RefreshSession expired = session(null, null, NOW, 2);
        when(refreshSessions.findByTokenHash(AuthService.sha256("refresh-token")))
                .thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.refresh("refresh-token", FINGERPRINT))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("REFRESH_TOKEN_EXPIRED"));
        verify(refreshSessions).revoke(expired.id(), "EXPIRED");
        verifyNoInteractions(identities);
    }

    @Test
    void concurrentRefreshRevokesTheFamilyInsteadOfIssuingTwoUsableSessions() {
        RefreshSession current = session(null, null, NOW.plusSeconds(60), 2);
        when(refreshSessions.findByTokenHash(AuthService.sha256("refresh-token")))
                .thenReturn(Optional.of(current));
        when(identities.findById(USER.id())).thenReturn(Optional.of(USER));
        when(accessTokens.issue(USER.toCurrentUser())).thenReturn(
                new AccessTokenService.IssuedAccessToken("next-access", NOW.plusSeconds(900)));
        when(refreshSessions.rotate(
                        org.mockito.ArgumentMatchers.eq(current.id()),
                        org.mockito.ArgumentMatchers.eq(2L),
                        anyString()))
                .thenReturn(false);

        assertThatThrownBy(() -> service.refresh("refresh-token", FINGERPRINT))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("REFRESH_TOKEN_REUSED"));
        verify(refreshSessions).revokeFamily(current.familyId(), "CONCURRENT_REUSE");
    }

    @Test
    void accessTokenVersionChangeRevokesOldClaims() {
        when(accessTokens.decode("old-access"))
                .thenReturn(new AccessTokenService.AccessTokenClaims(USER.id(), USER.tokenVersion() - 1));
        when(identities.findById(USER.id())).thenReturn(Optional.of(USER));

        assertThatThrownBy(() -> service.authenticateAccessToken("old-access"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo("ACCESS_TOKEN_REVOKED"));
    }

    @Test
    void logoutIsIdempotentAndRevokesKnownSession() {
        service.logout(null);
        verifyNoInteractions(refreshSessions);

        RefreshSession current = session(null, null, NOW.plusSeconds(60), 2);
        when(refreshSessions.findByTokenHash(AuthService.sha256("refresh-token")))
                .thenReturn(Optional.of(current));
        service.logout("refresh-token");

        verify(refreshSessions).revoke(current.id(), "LOGOUT");
        verify(auditService).recordSystem(
                "AUTH", "LOGOUT_COMPLETED", "SESSION", null,
                AuditOutcome.SUCCESS, null, "退出登录已处理");
    }

    @Test
    void fingerprintHashesMissingOrProvidedTransportValues() {
        assertThat(AuthService.RequestFingerprint.from(null, null))
                .isEqualTo(new AuthService.RequestFingerprint(
                        AuthService.sha256("unknown"), AuthService.sha256("unknown")));
        assertThat(AuthService.RequestFingerprint.from("127.0.0.1", "browser").ipHash())
                .isEqualTo(AuthService.sha256("127.0.0.1"));
    }

    private static RefreshSession session(
            String replacement, Instant revokedAt, Instant expiresAt, long version) {
        return new RefreshSession(
                "session-1", USER.id(), "family-1", AuthService.sha256("refresh-token"),
                replacement, NOW.minusSeconds(30), expiresAt, revokedAt, null, version);
    }

    private static UserIdentity user(UserStatus status, int tokenVersion) {
        return new UserIdentity(
                "user-1",
                "employee",
                "演示员工",
                "employee@example.test",
                "password-hash",
                "department-1",
                "研发部",
                status,
                tokenVersion,
                Set.of("EMPLOYEE"),
                Set.of("TICKET_CREATE", "AGENT_USE"));
    }
}
