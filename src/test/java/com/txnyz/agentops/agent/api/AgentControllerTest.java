package com.txnyz.agentops.agent.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.agent.application.ActionProposalService;
import com.txnyz.agentops.agent.application.AgentRepository;
import com.txnyz.agentops.agent.application.AgentService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AgentControllerTest {

    @Mock
    private AgentService agentService;
    @Mock
    private ActionProposalService proposalService;
    @Mock
    private AgentRepository repository;
    @Mock
    private ExecutorService agentExecutor;

    private AgentController controller;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules().build();
        controller = new AgentController(
                agentService, proposalService, repository, agentExecutor, objectMapper);
    }

    @Test
    void mapsStoredMessagesAndCitationsToThePublicContract() {
        Instant createdAt = Instant.parse("2026-07-12T01:00:00Z");
        AgentRepository.Message message = new AgentRepository.Message(
                "message-1", "conversation-1", "run-1", "ASSISTANT", "请重置 VPN 证书",
                """
                [{"documentId":"document-1","documentTitle":"VPN 手册","version":2,
                  "location":"第 3 节","excerpt":"重新签发设备证书"}]
                """,
                createdAt);
        when(agentService.messages("conversation-1", 0, 50))
                .thenReturn(PageResponse.of(List.of(message), 0, 50, 1));

        PageResponse<AgentController.MessageResponse> response =
                controller.messages("conversation-1", 0, 50);

        assertThat(response.total()).isEqualTo(1);
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo("message-1");
            assertThat(item.runId()).isEqualTo("run-1");
            assertThat(item.role()).isEqualTo("ASSISTANT");
            assertThat(item.content()).isEqualTo("请重置 VPN 证书");
            assertThat(item.createdAt()).isEqualTo(createdAt);
            assertThat(item.citations()).singleElement().satisfies(citation -> {
                assertThat(citation.documentId()).isEqualTo("document-1");
                assertThat(citation.documentTitle()).isEqualTo("VPN 手册");
                assertThat(citation.version()).isEqualTo(2);
                assertThat(citation.location()).isEqualTo("第 3 节");
                assertThat(citation.excerpt()).isEqualTo("重新签发设备证书");
            });
        });
    }

    @Test
    void rejectsInvalidMessagePaginationBeforeCallingTheService() {
        assertThatThrownBy(() -> controller.messages("conversation-1", 0, 101))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("PAGE_INVALID");
                });
        verifyNoInteractions(agentService);
    }

    @Test
    void mapsProposalActionTypeFromTheFrozenToolName() {
        Instant now = Instant.parse("2026-07-14T01:00:00Z");
        AgentRepository.ActionProposal proposal = new AgentRepository.ActionProposal(
                "proposal-1", "run-1", "user-1", "propose_service_request", "v1",
                "PENDING", "{}", "{\"subject\":\"IDE 许可证\"}", "hash",
                "proposal-proposal-1", now.plusSeconds(900), null, null, 0, now);

        AgentController.ProposalResponse response = AgentController.ProposalResponse.from(
                proposal, JsonMapper.builder().findAndAddModules().build());

        assertThat(response.actionType()).isEqualTo("SUBMIT_SERVICE_REQUEST");
        assertThat(response.payload().get("subject").asText()).isEqualTo("IDE 许可证");
    }
}
