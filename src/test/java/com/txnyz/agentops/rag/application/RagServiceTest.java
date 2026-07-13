package com.txnyz.agentops.rag.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.knowledge.application.KnowledgeRepository;
import com.txnyz.agentops.knowledge.application.KnowledgeVectorPort;
import com.txnyz.agentops.knowledge.domain.DocumentVisibility;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    private static final CurrentUser USER = new CurrentUser(
            "user-1", "employee", "演示员工", "department-1",
            Set.of("EMPLOYEE"), Set.of("AGENT_USE", "KNOWLEDGE_READ"), 0);

    @Mock
    private KnowledgeVectorPort vectorPort;
    @Mock
    private KnowledgeRepository knowledgeRepository;
    @Mock
    private CurrentUserProvider currentUserProvider;

    private RagService service;

    @BeforeEach
    void setUp() {
        AgentOpsProperties properties = new AgentOpsProperties(
                new AgentOpsProperties.Security(
                        "agentops", "01234567890123456789012345678901",
                        "", Duration.ofMinutes(15), Duration.ofDays(7), "http://localhost:5173", false),
                new AgentOpsProperties.Agent(true, 6, Duration.ofSeconds(120), Duration.ofMinutes(15)),
                new AgentOpsProperties.Rag(
                        true, 6, 0.62, "multilingual-e5-small", 384, "knowledge-v1", Duration.ofSeconds(5)));
        service = new RagService(vectorPort, knowledgeRepository, currentUserProvider, properties);
    }

    @Test
    void vectorRecallIsFilteredAgainByTheAuthoritativeMysqlPermissionCheck() {
        when(vectorPort.search("VPN 连接失败", USER, 6, 0.62)).thenReturn(List.of(
                new KnowledgeVectorPort.VectorHit("chunk-authorized", 0.91),
                new KnowledgeVectorPort.VectorHit("chunk-forbidden", 0.89)));
        when(knowledgeRepository.findAuthorizedChunks(
                        List.of("chunk-authorized", "chunk-forbidden"), USER))
                .thenReturn(List.of(chunk("chunk-authorized", "VPN 使用手册")));

        List<RagService.Evidence> evidence = service.search("  VPN 连接失败  ", USER);

        assertThat(evidence).singleElement().satisfies(item -> {
            assertThat(item.chunkId()).isEqualTo("chunk-authorized");
            assertThat(item.documentTitle()).isEqualTo("VPN 使用手册");
            assertThat(item.location()).isEqualTo("连接排查");
            assertThat(item.score()).isEqualTo(0.91);
        });
        verify(knowledgeRepository).findAuthorizedChunks(
                List.of("chunk-authorized", "chunk-forbidden"), USER);
    }

    @Test
    void noAuthorizedRecallReturnsNoEvidenceInsteadOfLeakingVectorContent() {
        when(vectorPort.search("机密文档", USER, 6, 0.62))
                .thenReturn(List.of(new KnowledgeVectorPort.VectorHit("chunk-forbidden", 0.99)));
        when(knowledgeRepository.findAuthorizedChunks(List.of("chunk-forbidden"), USER))
                .thenReturn(List.of());

        assertThat(service.search("机密文档", USER)).isEmpty();
    }

    @Test
    void blankQueryIsRejectedBeforeCallingExternalDependencies() {
        assertThatThrownBy(() -> service.search("  ", USER))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("RAG_QUERY_EMPTY");
                });
        verify(vectorPort, never()).search(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyDouble());
    }

    @Test
    void missingKnowledgeReadPermissionFailsBeforeVectorRecall() {
        CurrentUser unauthorized = new CurrentUser(
                "user-2", "guest", "访客", "department-1", Set.of(), Set.of(), 0);

        assertThatThrownBy(() -> service.search("VPN", unauthorized))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("KNOWLEDGE_READ_FORBIDDEN");
                });
        verify(vectorPort, never()).search(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyDouble());
    }

    private static KnowledgeRepository.Chunk chunk(String id, String title) {
        return new KnowledgeRepository.Chunk(
                id,
                "document-1",
                "version-1",
                0,
                "先确认网络正常，再重新连接 VPN。",
                "sha256",
                null,
                "连接排查",
                16,
                "INDEXED",
                title,
                1,
                DocumentVisibility.DEPARTMENT,
                USER.departmentId(),
                USER.id());
    }
}
