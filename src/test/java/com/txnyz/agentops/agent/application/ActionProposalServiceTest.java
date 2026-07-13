package com.txnyz.agentops.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class ActionProposalServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-11T08:00:00Z");
    private static final CurrentUser USER = new CurrentUser(
            "user-1", "employee", "演示员工", "department-1",
            Set.of("EMPLOYEE"), Set.of("AGENT_USE"), 0);

    @Mock
    private AgentRepository repository;
    @Mock
    private TicketService ticketService;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @Mock
    private AgentToolService tools;
    @Mock
    private ObjectMapper objectMapper;
    @Mock
    private AuditService auditService;

    private ActionProposalService service;

    @BeforeEach
    void setUp() {
        service = new ActionProposalService(
                repository,
                ticketService,
                currentUserProvider,
                tools,
                objectMapper,
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(currentUserProvider.requireCurrentUser()).thenReturn(USER);
    }

    @Test
    void repeatedConfirmationReturnsTheFrozenExecutedResultWithoutRepeatingTheWrite() {
        AgentRepository.ActionProposal executed = proposal("EXECUTED", NOW.plusSeconds(60), "hash", 1);
        when(repository.findProposalForUpdate(executed.id())).thenReturn(Optional.of(executed));

        AgentRepository.ActionProposal result = service.confirm(executed.id());

        assertThat(result.executedResourceId()).isEqualTo("ticket-1");
        verify(ticketService, never()).create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void expiredProposalIsPersistentlyExpiredAndCannotExecute() {
        AgentRepository.ActionProposal expired = proposal("PENDING", NOW.minusMillis(1), "hash", 0);
        when(repository.findProposalForUpdate(expired.id())).thenReturn(Optional.of(expired));
        when(repository.markProposalExpired(expired.id(), 0, NOW)).thenReturn(true);

        assertThatThrownBy(() -> service.confirm(expired.id()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(410);
                    assertThat(exception.code()).isEqualTo("PROPOSAL_EXPIRED");
                });
        verify(repository).markProposalExpired(expired.id(), 0, NOW);
        verify(ticketService, never()).create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void tamperedFrozenPayloadIsRejectedBeforeTheBusinessService() {
        AgentRepository.ActionProposal pending = proposal("PENDING", NOW.plusSeconds(60), "wrong-hash", 0);
        AgentToolService.NormalizedTicketArguments arguments = new AgentToolService.NormalizedTicketArguments(
                "VPN 认证失败", "MFA 失败", "network", TicketPriority.HIGH);
        when(repository.findProposalForUpdate(pending.id())).thenReturn(Optional.of(pending));
        when(objectMapper.readValue(
                        pending.normalizedArguments(), AgentToolService.NormalizedTicketArguments.class))
                .thenReturn(arguments);
        when(tools.json(arguments)).thenReturn("canonical-payload");

        assertThatThrownBy(() -> service.confirm(pending.id()))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("PROPOSAL_PAYLOAD_CHANGED"));
        verify(ticketService, never()).create(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    private static AgentRepository.ActionProposal proposal(
            String state, Instant expiresAt, String payloadHash, long version) {
        return new AgentRepository.ActionProposal(
                "proposal-1",
                "run-1",
                USER.id(),
                "propose_create_ticket",
                "v1",
                state,
                "{\"title\":\"VPN\"}",
                "{\"title\":\"VPN\"}",
                payloadHash,
                "proposal-proposal-1",
                expiresAt,
                state.equals("PENDING") ? null : NOW,
                state.equals("EXECUTED") ? "ticket-1" : null,
                version,
                NOW.minusSeconds(60));
    }
}
