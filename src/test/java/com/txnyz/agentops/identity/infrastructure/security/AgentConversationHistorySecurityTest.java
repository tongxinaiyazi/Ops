package com.txnyz.agentops.identity.infrastructure.security;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.txnyz.agentops.agent.api.AgentController;
import com.txnyz.agentops.agent.application.ActionProposalService;
import com.txnyz.agentops.agent.application.AgentOrchestrator;
import com.txnyz.agentops.agent.application.AgentRepository;
import com.txnyz.agentops.agent.application.AgentService;
import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.identity.application.AuthService;
import com.txnyz.agentops.shared.api.GlobalExceptionHandler;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AgentController.class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Import({
    AgentService.class,
    SecurityConfiguration.class,
    SecurityProblemWriter.class,
    MetricsAuthenticationFilter.class,
    JwtAuthenticationFilter.class,
    GlobalExceptionHandler.class,
    AgentConversationHistorySecurityTest.PropertiesConfiguration.class
})
class AgentConversationHistorySecurityTest {

    private static final String CONVERSATION_ID = "71000000-0000-0000-0000-000000000001";
    private static final CurrentUser EMPLOYEE_WITH_AGENT = new CurrentUser(
            "20000000-0000-0000-0000-000000000003",
            "employee",
            "演示员工",
            "00000000-0000-0000-0000-000000000001",
            Set.of("EMPLOYEE"),
            Set.of("AGENT_USE"),
            0);

    private final MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private ActionProposalService proposalService;
    @MockitoBean
    private AgentRepository repository;
    @MockitoBean
    private AgentOrchestrator orchestrator;
    @MockitoBean
    private CurrentUserProvider currentUserProvider;
    @MockitoBean
    private ExecutorService agentExecutor;
    @MockitoBean
    private AuditService auditService;

    AgentConversationHistorySecurityTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void historyRouteRejectsUnauthenticatedRequestsWithProblemDetails() throws Exception {
        mockMvc.perform(get("/api/v1/agent/conversations/{conversationId}/messages", CONVERSATION_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        verify(currentUserProvider, never()).requireCurrentUser();
    }

    @Test
    void historyRouteRejectsAuthenticatedUsersWithoutAgentPermission() throws Exception {
        CurrentUser employeeWithoutAgent = new CurrentUser(
                EMPLOYEE_WITH_AGENT.id(),
                EMPLOYEE_WITH_AGENT.username(),
                EMPLOYEE_WITH_AGENT.displayName(),
                EMPLOYEE_WITH_AGENT.departmentId(),
                EMPLOYEE_WITH_AGENT.roles(),
                Set.of("TICKET_READ_OWN"),
                EMPLOYEE_WITH_AGENT.tokenVersion());
        when(currentUserProvider.requireCurrentUser()).thenReturn(employeeWithoutAgent);

        mockMvc.perform(get("/api/v1/agent/conversations/{conversationId}/messages", CONVERSATION_ID)
                        .with(user(employeeWithoutAgent.username())))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("AGENT_USE_FORBIDDEN"));

        verify(repository, never()).findConversation(CONVERSATION_ID);
    }

    @Test
    void historyRouteConcealsConversationsOwnedByAnotherUser() throws Exception {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE_WITH_AGENT);
        when(repository.findConversation(CONVERSATION_ID)).thenReturn(java.util.Optional.of(
                new AgentRepository.Conversation(
                        CONVERSATION_ID,
                        "20000000-0000-0000-0000-000000000099",
                        EMPLOYEE_WITH_AGENT.departmentId(),
                        "受限会话",
                        "ACTIVE",
                        Instant.parse("2026-07-12T01:00:00Z"),
                        Instant.parse("2026-07-12T01:00:00Z"),
                        0,
                        null)));

        mockMvc.perform(get("/api/v1/agent/conversations/{conversationId}/messages", CONVERSATION_ID)
                        .with(user(EMPLOYEE_WITH_AGENT.username())))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"));

        verify(repository, never()).listMessagePage(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt());
        verify(repository, never()).countMessages(org.mockito.ArgumentMatchers.anyString());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class PropertiesConfiguration {

        @Bean
        AgentOpsProperties agentOpsProperties() {
            return new AgentOpsProperties(
                    new AgentOpsProperties.Security(
                            "agentops-test",
                            "test-only-jwt-secret-that-is-long-enough-for-hmac-signing-0001",
                            "test-only-metrics-token-that-is-long-enough-0001",
                            Duration.ofMinutes(15),
                            Duration.ofDays(7),
                            "http://localhost:5173",
                            false),
                    new AgentOpsProperties.Agent(false, 6, Duration.ofSeconds(120), Duration.ofMinutes(15)),
                    new AgentOpsProperties.Rag(
                            false, 6, 0.62, "fake-embedding", 384, "test-collection", Duration.ofSeconds(5)));
        }
    }
}
