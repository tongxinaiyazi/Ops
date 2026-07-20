package com.txnyz.agentops.agent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.agent.domain.AgentRunState;
import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class AgentOrchestratorTest {

    private static final Instant NOW = Instant.parse("2026-07-11T08:00:00Z");
    private static final CurrentUser USER = new CurrentUser(
            "user-1", "employee", "演示员工", "department-1",
            Set.of("EMPLOYEE"), Set.of("AGENT_USE"), 0);

    @Mock
    private ObjectProvider<ChatModel> chatModels;
    @Mock
    private ChatModel chatModel;
    @Mock
    private AgentToolService tools;
    @Mock
    private AgentRepository repository;
    @Mock
    private AuditService auditService;

    private AgentOpsProperties properties;

    @BeforeEach
    void setUp() {
        properties = new AgentOpsProperties(
                new AgentOpsProperties.Security(
                        "issuer", "test-secret-with-at-least-thirty-two-characters", "", Duration.ofMinutes(15),
                        Duration.ofDays(7), "http://localhost:5173", false),
                new AgentOpsProperties.Agent(true, 6, Duration.ofSeconds(120), Duration.ofMinutes(15)),
                new AgentOpsProperties.Rag(true, 6, 0.62, "fake", 384, "test", Duration.ofSeconds(5)));
        when(chatModels.getIfAvailable()).thenReturn(chatModel);
    }

    @Test
    void configuredStepPlanModelIsPreservedWhenRuntimeToolOptionsAreAdded() {
        stubEmptyToolSet();
        ChatResponse response = new ChatResponse(
                List.of(new Generation(new AssistantMessage("可追溯回答"))),
                ChatResponseMetadata.builder().build());
        when(chatModel.call(org.mockito.ArgumentMatchers.any(Prompt.class))).thenReturn(response);

        AgentOrchestrator orchestrator = orchestrator(Clock.fixed(NOW, ZoneId.of("UTC")));
        orchestrator.run(run(), USER, "VPN 怎么处理？");

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(prompt.capture());
        assertThat(prompt.getValue().getOptions())
                .isInstanceOfSatisfying(OpenAiChatOptions.class, options -> {
                    assertThat(options.getModel()).isEqualTo("step-3.7-flash");
                    assertThat(options.getMaxTokens()).isEqualTo(2048);
                    assertThat(options.getReasoningEffort()).isEqualTo("medium");
                });
        assertThat(prompt.getValue().getInstructions().getFirst().getText())
                .contains("必须直接调用 propose_create_ticket", "只有用户提供了工单 ID");
        verify(repository).markRunCompleted("run-1", 0, 0, 0, NOW);
        verify(auditService).recordAgentSuccess(
                USER, "AGENT", "AGENT_RUN_COMPLETED", "AGENT_RUN", "run-1", "Agent 运行已完成");
    }

    @Test
    void runStopsAtTheConfiguredDeadlineBeforeCallingTheModel() {
        stubEmptyToolSet();
        Clock advancingClock = org.mockito.Mockito.mock(Clock.class);
        when(advancingClock.instant()).thenReturn(
                NOW,
                NOW,
                NOW.plusSeconds(121),
                NOW.plusSeconds(121));

        AgentOrchestrator orchestrator = orchestrator(advancingClock);
        orchestrator.run(run(), USER, "问题");

        verify(chatModel, never()).call(org.mockito.ArgumentMatchers.any(Prompt.class));
        verify(repository).markRunFailed("run-1", "AGENT_TIMEOUT", 0, NOW.plusSeconds(121));
        verify(auditService).recordAgentFailure(
                USER, "AGENT_RUN_FAILED", "AGENT_RUN", "run-1", "AGENT_TIMEOUT", "Agent 运行超时");
    }

    @Test
    void explicitProposalIntentRestrictsAndForcesTheWriteProposalTool() {
        ToolCallback proposal = org.mockito.Mockito.mock(ToolCallback.class);
        when(proposal.getToolDefinition()).thenReturn(ToolDefinition.builder()
                .name("propose_create_ticket")
                .description("proposal")
                .inputSchema("{}")
                .build());
        when(tools.createTools(USER, "run-1")).thenReturn(new AgentToolService.ToolSet(
                List.of(proposal), new AgentToolService.AgentRunContext()));
        when(tools.ticketCategoryGuidance()).thenReturn("id=category-1; name=网络连接");
        ChatResponse response = new ChatResponse(
                List.of(new Generation(new AssistantMessage("等待提案工具"))),
                ChatResponseMetadata.builder().build());
        when(chatModel.call(org.mockito.ArgumentMatchers.any(Prompt.class))).thenReturn(response);

        AgentOrchestrator orchestrator = orchestrator(Clock.fixed(NOW, ZoneId.of("UTC")));
        orchestrator.run(run(), USER, "请帮我生成一张 VPN 工单提案");

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        OpenAiChatOptions options = (OpenAiChatOptions) promptCaptor.getValue().getOptions();
        assertThat(options.getToolCallbacks())
                .extracting(callback -> callback.getToolDefinition().name())
                .containsExactly("propose_create_ticket");
        assertThat(options.getToolChoice()).isEqualTo(Map.of(
                "type", "function", "function", Map.of("name", "propose_create_ticket")));
        assertThat(promptCaptor.getValue().getInstructions().getFirst().getText())
                .contains("id=category-1", "必须直接调用 propose_create_ticket");
    }

    @Test
    void serviceRequestIntentForcesOnlyTheServiceRequestProposalTool() {
        ToolCallback ticketProposal = org.mockito.Mockito.mock(ToolCallback.class);
        when(ticketProposal.getToolDefinition()).thenReturn(ToolDefinition.builder()
                .name("propose_create_ticket").description("ticket proposal").inputSchema("{}").build());
        ToolCallback serviceRequestProposal = org.mockito.Mockito.mock(ToolCallback.class);
        when(serviceRequestProposal.getToolDefinition()).thenReturn(ToolDefinition.builder()
                .name("propose_service_request").description("service request proposal").inputSchema("{}").build());
        when(tools.createTools(USER, "run-1")).thenReturn(new AgentToolService.ToolSet(
                List.of(ticketProposal, serviceRequestProposal), new AgentToolService.AgentRunContext()));
        when(tools.serviceRequestCatalogGuidance(USER))
                .thenReturn("id=catalog-1; name=软件许可证申请");
        ChatResponse response = new ChatResponse(
                List.of(new Generation(new AssistantMessage("等待服务申请提案工具"))),
                ChatResponseMetadata.builder().build());
        when(chatModel.call(org.mockito.ArgumentMatchers.any(Prompt.class))).thenReturn(response);

        orchestrator(Clock.fixed(NOW, ZoneId.of("UTC")))
                .run(run(), USER, "帮我生成软件许可证服务申请提案");

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        OpenAiChatOptions options = (OpenAiChatOptions) promptCaptor.getValue().getOptions();
        assertThat(options.getToolCallbacks())
                .extracting(callback -> callback.getToolDefinition().name())
                .containsExactly("propose_service_request");
        assertThat(options.getToolChoice()).isEqualTo(Map.of(
                "type", "function", "function", Map.of("name", "propose_service_request")));
        assertThat(promptCaptor.getValue().getInstructions().getFirst().getText())
                .contains("id=catalog-1", "不能改成普通故障工单");
    }

    private AgentOrchestrator orchestrator(Clock clock) {
        return new AgentOrchestrator(
                chatModels,
                tools,
                repository,
                properties,
                auditService,
                clock,
                "step-3.7-flash",
                2048,
                "medium");
    }

    private void stubEmptyToolSet() {
        when(tools.createTools(USER, "run-1")).thenReturn(new AgentToolService.ToolSet(
                List.of(), new AgentToolService.AgentRunContext()));
    }

    private static AgentRepository.AgentRun run() {
        return new AgentRepository.AgentRun(
                "run-1", "conversation-1", USER.id(), AgentRunState.QUEUED,
                "step-3.7-flash", "prompt-v1", "tools-v1", 0,
                null, null, null, NOW, null, 0, NOW);
    }
}
