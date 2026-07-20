package com.txnyz.agentops.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.rag.application.RagService;
import com.txnyz.agentops.servicerequest.application.ServiceRequestService;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.ticket.application.TicketService;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AgentToolServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-12T00:00:00Z");
    private static final CurrentUser USER = new CurrentUser(
            "user-1", "employee", "演示员工", "department-1",
            Set.of("EMPLOYEE"), Set.of("AGENT_USE"), 0);

    @Mock
    private RagService ragService;
    @Mock
    private TicketService ticketService;
    @Mock
    private ServiceRequestService serviceRequestService;
    @Mock
    private AgentRepository repository;
    @Mock
    private TransactionTemplate transactionTemplate;
    @Mock
    private AuditService auditService;

    private AgentToolService service;

    @BeforeEach
    void setUp() {
        AgentOpsProperties properties = new AgentOpsProperties(
                new AgentOpsProperties.Security(
                        "agentops", "01234567890123456789012345678901",
                        "", Duration.ofMinutes(15), Duration.ofDays(7), "http://localhost:5173", false),
                new AgentOpsProperties.Agent(true, 6, Duration.ofSeconds(120), Duration.ofMinutes(15)),
                new AgentOpsProperties.Rag(
                        true, 6, 0.62, "fake", 384, "test", Duration.ofSeconds(5)));
        ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();
        service = new AgentToolService(
                ragService,
                ticketService,
                serviceRequestService,
                repository,
                properties,
                objectMapper,
                transactionTemplate,
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void toolsetExposesOnlyTheSixApprovedTools() {
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-1");

        assertThat(toolSet.callbacks())
                .extracting(callback -> callback.getToolDefinition().name())
                .containsExactly(
                        "search_knowledge",
                        "list_my_tickets",
                        "get_ticket_detail",
                        "list_my_service_requests",
                        "propose_create_ticket",
                        "propose_service_request");
        assertThat(toolSet.context().citations()).isEmpty();
        assertThat(toolSet.context().hasProposal()).isFalse();
    }

    @Test
    void categoryGuidanceUsesTheBoundedServerSideWhitelist() {
        when(ticketService.categoryViews()).thenReturn(List.of(
                new TicketService.CategoryView(
                        "category-1", "NETWORK", "网络连接", TicketPriority.HIGH)));

        assertThat(service.ticketCategoryGuidance())
                .contains("必须使用其中的 id", "id=category-1", "code=NETWORK", "defaultPriority=HIGH");
    }

    @Test
    void serviceRequestGuidanceUsesTheAuthorizedServerSideCatalog() {
        when(serviceRequestService.catalogViewsForAgent(USER)).thenReturn(List.of(
                new ServiceRequestService.CatalogView(
                        "catalog-1", "SOFTWARE_LICENSE", "软件许可证申请", "申请标准软件席位",
                        "软件与账号", true, "category-1", 24, true)));

        assertThat(service.serviceRequestCatalogGuidance(USER))
                .contains("必须使用其中的 id", "id=catalog-1", "code=SOFTWARE_LICENSE",
                        "approvalRequired=true");
    }

    @Test
    void searchToolReturnsEvidenceAndEmitsSanitizedTraceableCitation() {
        String longContent = "A".repeat(240);
        RagService.Evidence evidence = new RagService.Evidence(
                "chunk-1", "document-1", "VPN 手册", 2, "连接排查", longContent, 0.91);
        when(ragService.search("VPN 认证失败", USER)).thenReturn(List.of(evidence));
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-1");

        String output = callback(toolSet, "search_knowledge")
                .call("{\"query\":\"VPN 认证失败\"}");

        assertThat(output).contains("sufficientEvidence", "VPN 手册", "连接排查");
        assertThat(toolSet.context().citations()).singleElement().satisfies(citation -> {
            assertThat(citation.documentId()).isEqualTo("document-1");
            assertThat(citation.excerpt()).hasSize(221).endsWith("…");
        });
        verify(repository).appendEvent(
                eq("run-1"), eq("citation.added"),
                org.mockito.ArgumentMatchers.contains("document-1"), eq(NOW));
        verify(auditService).recordAgentSuccess(
                USER, "AGENT", "AGENT_TOOL_SEARCH_KNOWLEDGE", "AGENT_RUN", "run-1",
                "Agent 已执行权限感知知识检索");
    }

    @Test
    void ticketReadToolsUseServerInjectedIdentityAndReturnOnlyServiceResults() {
        Ticket ticket = ticket();
        when(ticketService.listForAgent(USER, 10)).thenReturn(List.of(ticket));
        when(ticketService.getForAgent(USER, ticket.id())).thenReturn(ticket);
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-1");

        String listed = callback(toolSet, "list_my_tickets").call("{}");
        String detailed = callback(toolSet, "get_ticket_detail")
                .call("{\"ticketId\":\"ticket-1\"}");

        assertThat(listed).contains("IT-20260712-0001", "OPEN", "HIGH");
        assertThat(detailed).contains("ticket-1", "VPN 无法连接");
        verify(ticketService).listForAgent(USER, 10);
        verify(ticketService).getForAgent(USER, ticket.id());
        verify(auditService).recordAgentSuccess(
                USER, "AGENT", "AGENT_TOOL_LIST_TICKETS", "USER", USER.id(),
                "Agent 已读取用户可见工单列表");
        verify(auditService).recordAgentSuccess(
                USER, "AGENT", "AGENT_TOOL_GET_TICKET", "TICKET", ticket.id(),
                "Agent 已读取授权工单详情");
    }

    @Test
    void serviceRequestReadToolUsesTheExplicitAuthenticatedIdentity() {
        ServiceRequest request = serviceRequest();
        when(serviceRequestService.listForAgent(USER, 10)).thenReturn(List.of(request));
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-1");

        String output = callback(toolSet, "list_my_service_requests").call("{}");

        assertThat(output).contains("SR-20260712-0001", "软件许可证申请", "PENDING_APPROVAL");
        verify(serviceRequestService).listForAgent(USER, 10);
        verify(auditService).recordAgentSuccess(
                USER, "AGENT", "AGENT_TOOL_LIST_SERVICE_REQUESTS", "USER", USER.id(),
                "Agent 已读取用户本人的服务申请列表");
    }

    @Test
    @SuppressWarnings("unchecked")
    void writeToolPersistsAnImmutableProposalAndNeverCreatesATicket() {
        doAnswer(invocation -> {
            Consumer<TransactionStatus> transaction = invocation.getArgument(0);
            transaction.accept(org.mockito.Mockito.mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any(Consumer.class));
        when(repository.findProposalForRun("run-1")).thenReturn(Optional.empty());
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-1");

        String output = callback(toolSet, "propose_create_ticket").call(
                "{\"title\":\"  VPN 认证失败  \",\"description\":\"  MFA 通过后仍失败  \","
                        + "\"categoryId\":\"network\",\"priority\":\"HIGH\"}");

        assertThat(output).contains("PENDING", "必须由用户确认");
        assertThat(toolSet.context().hasProposal()).isTrue();
        ArgumentCaptor<AgentRepository.ActionProposal> proposalCaptor =
                ArgumentCaptor.forClass(AgentRepository.ActionProposal.class);
        verify(repository).insertProposal(proposalCaptor.capture());
        AgentRepository.ActionProposal proposal = proposalCaptor.getValue();
        assertThat(proposal.runId()).isEqualTo("run-1");
        assertThat(proposal.ownerId()).isEqualTo(USER.id());
        assertThat(proposal.toolName()).isEqualTo("propose_create_ticket");
        assertThat(proposal.toolVersion()).isEqualTo("v1");
        assertThat(proposal.state()).isEqualTo("PENDING");
        assertThat(proposal.normalizedArguments()).contains(
                "VPN 认证失败", "MFA 通过后仍失败", "network", "HIGH");
        assertThat(proposal.previewJson()).isEqualTo(proposal.normalizedArguments());
        assertThat(proposal.payloadHash()).matches("[0-9a-f]{64}");
        assertThat(proposal.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        verify(repository).appendEvent(
                eq("run-1"), eq("proposal.created"),
                org.mockito.ArgumentMatchers.contains(proposal.id()), eq(NOW));
        verify(repository).appendEvent(
                eq("run-1"), eq("run.waiting_confirmation"),
                org.mockito.ArgumentMatchers.contains("run-1"), eq(NOW));
        verify(ticketService, never()).create(any(), anyString(), anyString());
    }

    @Test
    void invalidOrRepeatedProposalCannotCrossTheHumanConfirmationBoundary() {
        AgentToolService.ToolSet invalidSet = service.createTools(USER, "run-invalid");
        assertThatThrownBy(() -> callback(invalidSet, "propose_create_ticket")
                        .call("{\"title\":\"\",\"description\":\"x\","
                                + "\"categoryId\":\"network\",\"priority\":\"HIGH\"}"))
                .hasRootCauseInstanceOf(ApiException.class);
        verify(repository, never()).insertProposal(
                org.mockito.ArgumentMatchers.argThat(proposal -> "run-invalid".equals(proposal.runId())));

        when(repository.findProposalForRun("run-existing"))
                .thenReturn(Optional.of(existingProposal()));
        AgentToolService.ToolSet existingSet = service.createTools(USER, "run-existing");
        assertThatThrownBy(() -> callback(existingSet, "propose_create_ticket")
                        .call("{\"title\":\"VPN\",\"description\":\"失败\","
                                + "\"categoryId\":\"network\",\"priority\":\"HIGH\"}"))
                .hasRootCauseInstanceOf(ApiException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void serviceRequestWriteToolOnlyPersistsAnImmutableProposal() {
        doAnswer(invocation -> {
            Consumer<TransactionStatus> transaction = invocation.getArgument(0);
            transaction.accept(org.mockito.Mockito.mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any(Consumer.class));
        when(repository.findProposalForRun("run-service-request")).thenReturn(Optional.empty());
        when(serviceRequestService.catalogViewsForAgent(USER)).thenReturn(List.of(
                new ServiceRequestService.CatalogView(
                        "catalog-1", "SOFTWARE_LICENSE", "软件许可证申请", "申请标准软件席位",
                        "软件与账号", true, "category-1", 24, true)));
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-service-request");

        String output = callback(toolSet, "propose_service_request").call(
                "{\"catalogItemId\":\"catalog-1\",\"subject\":\"IDE 专业版许可证\"," +
                        "\"justification\":\"项目开发需要\",\"neededBy\":\"2026-07-20\"}");

        assertThat(output).contains("PENDING", "必须由用户确认");
        ArgumentCaptor<AgentRepository.ActionProposal> captor =
                ArgumentCaptor.forClass(AgentRepository.ActionProposal.class);
        verify(repository).insertProposal(captor.capture());
        assertThat(captor.getValue().toolName()).isEqualTo("propose_service_request");
        assertThat(captor.getValue().normalizedArguments())
                .contains("catalog-1", "IDE 专业版许可证", "2026-07-20");
        verify(serviceRequestService, never()).create(any(), anyString(), anyString());
    }

    @Test
    void emptyKnowledgeResultExplicitlySignalsInsufficientEvidence() {
        when(ragService.search("未知问题", USER)).thenReturn(List.of());
        AgentToolService.ToolSet toolSet = service.createTools(USER, "run-1");

        String output = callback(toolSet, "search_knowledge")
                .call("{\"query\":\"未知问题\"}");

        assertThat(output).contains("\"sufficientEvidence\":false");
        assertThat(toolSet.context().citations()).isEmpty();
    }

    private static ToolCallback callback(AgentToolService.ToolSet toolSet, String name) {
        return toolSet.callbacks().stream()
                .filter(callback -> callback.getToolDefinition().name().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static Ticket ticket() {
        return new Ticket(
                "ticket-1", "IT-20260712-0001", "VPN 无法连接", "认证失败",
                "network", "网络与访问", TicketPriority.HIGH, TicketStatus.OPEN,
                USER.id(), USER.displayName(), USER.departmentId(), "研发部",
                null, null, NOW.plusSeconds(3600), null, NOW, NOW, 0);
    }

    private static ServiceRequest serviceRequest() {
        return new ServiceRequest(
                "request-1", "SR-20260712-0001", "catalog-1", "SOFTWARE_LICENSE",
                "软件许可证申请", "软件与账号", true, "category-1", "IDE 专业版许可证",
                "项目开发需要", LocalDate.parse("2026-07-20"), NOW.plusSeconds(86400),
                ServiceRequestStatus.PENDING_APPROVAL, "MANUAL", USER.id(), USER.displayName(),
                USER.departmentId(), "研发部", null, null, null, null, null, null, null, null,
                null, null, null, NOW, NOW, 0);
    }

    private static AgentRepository.ActionProposal existingProposal() {
        return new AgentRepository.ActionProposal(
                "proposal-1", "run-existing", USER.id(), "propose_create_ticket", "v1",
                "PENDING", "{}", "{}", "hash", "proposal-proposal-1",
                NOW.plusSeconds(60), null, null, 0, NOW);
    }
}
