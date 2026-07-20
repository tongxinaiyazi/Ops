package com.txnyz.agentops.audit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.domain.AuditEvent;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuditServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-11T01:00:00Z");

    @Mock
    private AuditRepository repository;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Captor
    private ArgumentCaptor<AuditEvent> eventCaptor;

    @Captor
    private ArgumentCaptor<AuditRepository.AuditQuery> queryCaptor;

    @Test
    void redactsSecretsBeforePersistingSummary() {
        AuditService service = service();

        service.recordSuccess(
                user(Set.of("EMPLOYEE"), Set.of()),
                "TICKET",
                "TICKET_CREATED",
                "TICKET",
                "ticket-1",
                "password=clear token:abc123456789 Authorization=Bearer.secret.value");

        verify(repository).insert(eventCaptor.capture());
        AuditEvent event = eventCaptor.getValue();
        assertThat(event.summary())
                .doesNotContain("clear", "abc123456789", "Bearer.secret.value")
                .contains("password=[REDACTED]", "token=[REDACTED]", "Authorization=[REDACTED]");
        assertThat(event.occurredAt()).isEqualTo(NOW);
    }

    @Test
    void persistsDeniedAttemptWhenCallerLacksAuditPermission() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(user(Set.of("EMPLOYEE"), Set.of()));
        AuditService service = service();

        assertThatThrownBy(() -> service.list(0, 20, null, null, null))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("AUDIT_READ_FORBIDDEN");
                });

        verify(repository).insert(eventCaptor.capture());
        assertThat(eventCaptor.getValue().outcome().name()).isEqualTo("DENIED");
    }

    @Test
    void leadEngineerTicketAuthorityDoesNotGrantAuditRead() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(user(
                Set.of("LEAD_ENGINEER"), Set.of("TICKET_MANAGE", "TICKET_MANAGE_ALL")));
        AuditService service = service();

        assertThatThrownBy(() -> service.list(0, 20, null, null, null))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("AUDIT_READ_FORBIDDEN");
                });
    }

    @Test
    void restrictsNonAdminAuditorToOwnDepartment() {
        CurrentUser auditor = user(Set.of("AUDITOR"), Set.of("AUDIT_READ"));
        when(currentUserProvider.requireCurrentUser()).thenReturn(auditor);
        when(repository.list(any())).thenReturn(List.of());
        when(repository.count(any())).thenReturn(0L);
        AuditService service = service();

        service.list(1, 25, "ticket", null, "TICKET");

        verify(repository).list(queryCaptor.capture());
        AuditRepository.AuditQuery query = queryCaptor.getValue();
        assertThat(query.scope()).isEqualTo(AuditRepository.AuditScope.DEPARTMENT);
        assertThat(query.departmentId()).isEqualTo("department-1");
        assertThat(query.offset()).isEqualTo(25);
        assertThat(query.limit()).isEqualTo(25);
    }

    @Test
    void givesAdministratorGlobalAuditScope() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(user(Set.of("ADMIN"), Set.of("AUDIT_READ")));
        when(repository.list(any())).thenReturn(List.of());
        when(repository.count(any())).thenReturn(0L);
        AuditService service = service();

        service.list(0, 20, null, null, null);

        verify(repository).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().scope()).isEqualTo(AuditRepository.AuditScope.ALL);
    }

    private AuditService service() {
        return new AuditService(repository, currentUserProvider, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static CurrentUser user(Set<String> roles, Set<String> permissions) {
        return new CurrentUser(
                "user-1", "auditor", "审计员", "department-1", roles, permissions, 0);
    }
}
