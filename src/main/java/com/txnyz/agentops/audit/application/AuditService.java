package com.txnyz.agentops.audit.application;

import com.txnyz.agentops.audit.domain.AuditActorType;
import com.txnyz.agentops.audit.domain.AuditEvent;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Clock;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_SUMMARY_LENGTH = 500;
    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)(api[-_ ]?key|password|passwd|token|secret|authorization)\\s*[:=]\\s*[^\\s,;]+"
    );
    private static final Pattern BEARER_TOKEN =
            Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._~+/-]{8,}={0,2}");
    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("[\\p{Cc}&&[^\\t]]+");

    private final AuditRepository repository;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public AuditService(
            AuditRepository repository, CurrentUserProvider currentUserProvider, Clock clock) {
        this.repository = repository;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @Transactional
    public void recordSuccess(
            CurrentUser actor,
            String category,
            String action,
            String resourceType,
            String resourceId,
            String summary) {
        record(actor, AuditActorType.USER, category, action, resourceType, resourceId,
                AuditOutcome.SUCCESS, null, summary);
    }

    @Transactional
    public void recordAgentSuccess(
            CurrentUser actor,
            String category,
            String action,
            String resourceType,
            String resourceId,
            String summary) {
        record(actor, AuditActorType.AGENT, category, action, resourceType, resourceId,
                AuditOutcome.SUCCESS, null, summary);
    }

    @Transactional
    public void recordAgentFailure(
            CurrentUser actor,
            String action,
            String resourceType,
            String resourceId,
            String errorCode,
            String summary) {
        record(actor, AuditActorType.AGENT, "AGENT", action, resourceType, resourceId,
                AuditOutcome.FAILED, errorCode, summary);
    }

    @Transactional
    public void recordSystem(
            String category,
            String action,
            String resourceType,
            String resourceId,
            AuditOutcome outcome,
            String errorCode,
            String summary) {
        record(null, AuditActorType.SYSTEM, category, action, resourceType, resourceId,
                outcome, errorCode, summary);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public PageResponse<AuditEvent> list(
            int page, int size, String keyword, AuditOutcome outcome, String category) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        if (!user.hasRole("ADMIN") && !user.hasPermission("AUDIT_READ")) {
            record(user, AuditActorType.USER, "AUDIT", "AUDIT_EVENTS_READ", "AUDIT_EVENT", null,
                    AuditOutcome.DENIED, "AUDIT_READ_FORBIDDEN", "审计事件访问被拒绝");
            throw ApiException.forbidden("AUDIT_READ_FORBIDDEN", "没有审计读取权限");
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.badRequest("AUDIT_PAGE_INVALID", "分页参数无效");
        }
        String safeKeyword = normalizeOptional(keyword, 100);
        String safeCategory = normalizeOptional(category, 50);
        boolean global = user.hasRole("ADMIN") || user.hasPermission("SYSTEM_ADMIN");
        AuditRepository.AuditQuery query = new AuditRepository.AuditQuery(
                global ? AuditRepository.AuditScope.ALL : AuditRepository.AuditScope.DEPARTMENT,
                user.departmentId(), outcome, safeCategory, safeKeyword, page * size, size);
        PageResponse<AuditEvent> result =
                PageResponse.of(repository.list(query), page, size, repository.count(query));
        record(user, AuditActorType.USER, "AUDIT", "AUDIT_EVENTS_READ", "AUDIT_EVENT", null,
                AuditOutcome.SUCCESS, null, "审计事件列表已读取");
        return result;
    }

    private void record(
            CurrentUser actor,
            AuditActorType actorType,
            String category,
            String action,
            String resourceType,
            String resourceId,
            AuditOutcome outcome,
            String errorCode,
            String summary) {
        repository.insert(new AuditEvent(
                0,
                actor == null ? null : actor.id(),
                actor == null ? "系统" : actor.username(),
                actor == null ? null : actor.departmentId(),
                actorType,
                requiredToken(category, 50),
                requiredToken(action, 100),
                normalizeOptional(resourceType, 50),
                normalizeOptional(resourceId, 64),
                outcome,
                normalizeOptional(errorCode, 100),
                currentTraceId(),
                sanitizeSummary(summary),
                clock.instant()));
    }

    private static String currentTraceId() {
        String traceId = MDC.get("traceId");
        return traceId == null || traceId.isBlank()
                ? "system-" + UUID.randomUUID().toString().replace("-", "")
                : traceId.substring(0, Math.min(traceId.length(), 64));
    }

    static String sanitizeSummary(String value) {
        String safe = value == null ? "" : CONTROL_CHARACTERS.matcher(value).replaceAll(" ");
        safe = BEARER_TOKEN.matcher(safe).replaceAll("Bearer [REDACTED]");
        safe = SECRET_ASSIGNMENT.matcher(safe).replaceAll("$1=[REDACTED]").strip();
        return safe.length() <= MAX_SUMMARY_LENGTH ? safe : safe.substring(0, MAX_SUMMARY_LENGTH);
    }

    private static String requiredToken(String value, int maxLength) {
        String normalized = normalizeOptional(value, maxLength);
        if (normalized == null) {
            throw new IllegalArgumentException("Audit token is required");
        }
        return normalized;
    }

    private static String normalizeOptional(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = CONTROL_CHARACTERS.matcher(value).replaceAll("").strip();
        return normalized.substring(0, Math.min(normalized.length(), maxLength));
    }
}
