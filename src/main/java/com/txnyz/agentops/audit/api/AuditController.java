package com.txnyz.agentops.audit.api;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.audit.domain.AuditActorType;
import com.txnyz.agentops.audit.domain.AuditEvent;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import com.txnyz.agentops.shared.api.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/audit/events")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public PageResponse<AuditEventResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 100) String keyword,
            @RequestParam(name = "result", required = false) AuditOutcome outcome,
            @RequestParam(required = false) @Pattern(regexp = "[A-Z][A-Z0-9_]{0,49}") String category) {
        PageResponse<AuditEvent> result = auditService.list(page, size, keyword, outcome, category);
        return PageResponse.of(
                result.items().stream().map(AuditEventResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    public record AuditEventResponse(
            String id,
            Instant occurredAt,
            String actorName,
            AuditActorType actorType,
            String action,
            String resourceType,
            String resourceId,
            AuditOutcome result,
            String traceId,
            String summary) {

        static AuditEventResponse from(AuditEvent event) {
            return new AuditEventResponse(
                    Long.toString(event.id()),
                    event.occurredAt(),
                    event.actorName(),
                    event.actorType(),
                    event.action(),
                    event.resourceType() == null ? "" : event.resourceType(),
                    event.resourceId() == null ? "" : event.resourceId(),
                    event.outcome(),
                    event.traceId(),
                    event.summary());
        }
    }
}
