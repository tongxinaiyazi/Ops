package com.txnyz.agentops.audit.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.audit.domain.AuditActorType;
import com.txnyz.agentops.audit.domain.AuditEvent;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import com.txnyz.agentops.shared.api.PageResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuditControllerTest {

    @Mock
    private AuditService auditService;

    @Test
    void mapsPersistenceFieldsToStableFrontendContract() {
        AuditEvent event = new AuditEvent(
                42L, null, "系统", null, AuditActorType.SYSTEM, "KNOWLEDGE",
                "KNOWLEDGE_INDEX_COMPLETED", null, null, AuditOutcome.SUCCESS, null,
                "trace-12345678", "知识版本已发布", Instant.parse("2026-07-11T01:00:00Z"));
        when(auditService.list(0, 20, null, null, null))
                .thenReturn(PageResponse.of(List.of(event), 0, 20, 1));

        PageResponse<AuditController.AuditEventResponse> response =
                new AuditController(auditService).list(0, 20, null, null, null);

        AuditController.AuditEventResponse item = response.items().getFirst();
        assertThat(item.id()).isEqualTo("42");
        assertThat(item.actorType()).isEqualTo(AuditActorType.SYSTEM);
        assertThat(item.resourceType()).isEmpty();
        assertThat(item.resourceId()).isEmpty();
        assertThat(item.result()).isEqualTo(AuditOutcome.SUCCESS);
    }
}
