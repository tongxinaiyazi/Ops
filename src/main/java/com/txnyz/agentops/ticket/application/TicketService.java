package com.txnyz.agentops.ticket.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.identity.domain.UserIdentity;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TicketService {

    private static final DateTimeFormatter TICKET_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final TicketRepository tickets;
    private final TicketIdempotencyRepository idempotency;
    private final TicketAccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final IdentityRepository identities;
    private final Clock clock;

    public TicketService(
            TicketRepository tickets,
            TicketIdempotencyRepository idempotency,
            TicketAccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            IdentityRepository identities,
            Clock clock) {
        this.tickets = tickets;
        this.idempotency = idempotency;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.identities = identities;
        this.clock = clock;
    }

    @Transactional
    public Ticket create(CreateCommand command, String idempotencyKey, String source) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireCreate(user);
        String requestHash = requestHash(command);
        String claimId = UUID.randomUUID().toString();
        boolean claimed = idempotency.claim(
                claimId, user.id(), idempotencyKey, requestHash, clock.instant().plusSeconds(86400));
        if (!claimed) {
            TicketIdempotencyRepository.Record existing = idempotency.find(user.id(), idempotencyKey)
                    .orElseThrow(() -> ApiException.conflict("IDEMPOTENCY_CONFLICT", "幂等请求正在处理"));
            if (!existing.requestHash().equals(requestHash)) {
                throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "同一幂等键不能用于不同请求");
            }
            if ("COMPLETED".equals(existing.state()) && existing.resourceId() != null) {
                return tickets.findById(existing.resourceId())
                        .orElseThrow(() -> ApiException.conflict("IDEMPOTENCY_RESULT_MISSING", "原请求结果不可用"));
            }
            throw ApiException.conflict("IDEMPOTENCY_IN_PROGRESS", "相同请求正在处理");
        }

        TicketRepository.Category category = tickets.findCategory(command.categoryId())
                .orElseThrow(() -> ApiException.badRequest("CATEGORY_INVALID", "工单分类无效"));
        TicketPriority priority = command.priority() == null ? category.defaultPriority() : command.priority();
        Instant now = clock.instant();
        String ticketId = UUID.randomUUID().toString();
        Ticket ticket = new Ticket(
                ticketId,
                "IT-" + TICKET_DATE.format(now) + '-' + ticketId.substring(0, 8).toUpperCase(Locale.ROOT),
                command.title().strip(),
                command.description().strip(),
                category.id(),
                category.name(),
                priority,
                TicketStatus.OPEN,
                user.id(),
                user.displayName(),
                user.departmentId(),
                "",
                null,
                null,
                now.plusSeconds(category.targetMinutes() * 60L),
                null,
                now,
                now,
                0);
        tickets.insert(ticket, source);
        tickets.addActivity(new TicketRepository.Activity(
                UUID.randomUUID().toString(), ticket.id(), user.id(), user.displayName(), "CREATED", null, TicketStatus.OPEN,
                "工单已创建", now));
        idempotency.complete(claimId, ticket.id());
        auditService.recordSuccess(
                user, "TICKET", "TICKET_CREATED", "TICKET", ticket.id(), "工单已创建");
        return tickets.findById(ticket.id()).orElse(ticket);
    }

    /**
     * Creates the technical fulfilment ticket for an already-authorized service request.
     * Requester identity and category come from the locked service-request aggregate; the
     * authenticated service-desk engineer is always the assignee.
     */
    @Transactional
    public Ticket createForServiceRequest(ServiceRequestTicketCommand command) {
        CurrentUser engineer = currentUserProvider.requireCurrentUser();
        boolean global = engineer.hasRole("ADMIN") || engineer.hasPermission("TICKET_MANAGE_ALL");
        if (!global
                && (!engineer.hasPermission("TICKET_MANAGE")
                        || !engineer.departmentId().equals(command.requesterDepartmentId()))) {
            throw ApiException.forbidden(
                    "SERVICE_REQUEST_TICKET_FORBIDDEN", "没有权限为该服务申请创建履约工单");
        }
        TicketRepository.Category category = tickets.findCategory(command.categoryId())
                .orElseThrow(() -> ApiException.badRequest("CATEGORY_INVALID", "工单分类无效"));
        Instant now = clock.instant();
        String ticketId = UUID.randomUUID().toString();
        Ticket ticket = new Ticket(
                ticketId,
                "IT-" + TICKET_DATE.format(now) + '-' + ticketId.substring(0, 8).toUpperCase(Locale.ROOT),
                command.subject().strip(),
                ("服务申请 " + command.requestNo() + "\n" + command.justification()).strip(),
                category.id(),
                category.name(),
                category.defaultPriority(),
                TicketStatus.ASSIGNED,
                command.requesterId(),
                command.requesterName(),
                command.requesterDepartmentId(),
                "",
                engineer.id(),
                engineer.displayName(),
                command.targetDueAt(),
                null,
                now,
                now,
                0);
        tickets.insert(ticket, "SERVICE_REQUEST");
        tickets.addActivity(new TicketRepository.Activity(
                UUID.randomUUID().toString(), ticket.id(), engineer.id(), engineer.displayName(),
                "SERVICE_REQUEST_FULFILLMENT_STARTED", null, TicketStatus.ASSIGNED,
                "由服务申请 " + command.requestNo() + " 生成并指派", now));
        auditService.recordSuccess(
                engineer, "TICKET", "TICKET_CREATED_FROM_SERVICE_REQUEST", "TICKET", ticket.id(),
                "服务申请履约工单已创建");
        return tickets.findById(ticket.id()).orElse(ticket);
    }

    @Transactional(readOnly = true)
    public PageResponse<Ticket> list(
            int page,
            int size,
            TicketStatus status,
            String keyword,
            String sort,
            String direction) {
        return list(page, size, status, keyword, TicketQueue.ALL, sort, direction);
    }

    @Transactional(readOnly = true)
    public PageResponse<Ticket> list(
            int page,
            int size,
            TicketStatus status,
            String keyword,
            TicketQueue queue,
            String sort,
            String direction) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        TicketQueue effectiveQueue = queue == null ? TicketQueue.ALL : queue;
        accessPolicy.requireQueue(user, effectiveQueue);
        String safeSort = switch (sort == null ? "updatedAt" : sort) {
            case "createdAt" -> "CREATED_AT";
            case "slaDueAt" -> "SLA_DUE_AT";
            case "priority" -> "PRIORITY";
            default -> "UPDATED_AT";
        };
        String safeDirection = "asc".equalsIgnoreCase(direction) ? "ASC" : "DESC";
        Instant now = clock.instant();
        TicketRepository.TicketQuery query = new TicketRepository.TicketQuery(
                accessPolicy.scope(user),
                user.id(),
                user.departmentId(),
                status,
                keyword == null || keyword.isBlank() ? null : keyword.strip(),
                effectiveQueue,
                now.plusSeconds(3600),
                safeSort,
                safeDirection,
                page * size,
                size);
        return PageResponse.of(tickets.list(query), page, size, tickets.count(query));
    }

    @Transactional(readOnly = true)
    public TicketDetail get(String id) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireRead(user);
        Ticket ticket = tickets.findById(id)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "工单不存在"));
        accessPolicy.requireVisible(user, ticket);
        return new TicketDetail(ticket, tickets.listActivities(id));
    }

    @Transactional
    public Ticket changeStatus(String id, TicketStatus target, long version, String comment) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireRead(user);
        Ticket current = tickets.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "工单不存在"));
        accessPolicy.requireVisible(user, current);
        if (target == TicketStatus.CANCELLED && current.isRequester(user.id()) && current.status() == TicketStatus.OPEN) {
            // The requester may cancel only an untouched open ticket.
        } else {
            accessPolicy.requireManage(user, current);
        }
        current.requireTransition(target);
        if (current.version() != version) {
            throw ApiException.conflict("TICKET_VERSION_CONFLICT", "工单已被其他人修改，请刷新后重试");
        }
        Instant now = clock.instant();
        if (!tickets.updateStatus(id, current.status(), target, version, now)) {
            throw ApiException.conflict("TICKET_VERSION_CONFLICT", "工单已被其他人修改，请刷新后重试");
        }
        tickets.addActivity(new TicketRepository.Activity(
                UUID.randomUUID().toString(), id, user.id(), user.displayName(), "STATUS_CHANGED", current.status(), target,
                comment == null || comment.isBlank() ? null : comment.strip(), now));
        auditService.recordSuccess(
                user, "TICKET", "TICKET_STATUS_CHANGED", "TICKET", id,
                "工单状态已更新为 " + target.name());
        return tickets.findById(id).orElseThrow();
    }

    @Transactional
    public Ticket assign(String id, String assigneeId, long version) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireRead(user);
        Ticket current = tickets.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "工单不存在"));
        accessPolicy.requireVisible(user, current);
        accessPolicy.requireManage(user, current);
        UserIdentity assignee = identities.findById(assigneeId)
                .filter(UserIdentity::isActive)
                .filter(TicketService::isServiceDeskEngineer)
                .orElseThrow(() -> ApiException.badRequest("ASSIGNEE_INVALID", "指派对象不是可用的服务台工程师"));
        if (!user.hasRole("ADMIN")
                && !user.hasPermission("TICKET_MANAGE_ALL")
                && !current.requesterDepartmentId().equals(assignee.departmentId())) {
            throw ApiException.forbidden("ASSIGNEE_DEPARTMENT_FORBIDDEN", "不能把工单指派到其他部门");
        }
        if (current.version() != version || !tickets.assign(id, assigneeId, version, clock.instant())) {
            throw ApiException.conflict("TICKET_VERSION_CONFLICT", "工单已被其他人修改，请刷新后重试");
        }
        tickets.addActivity(new TicketRepository.Activity(
                UUID.randomUUID().toString(), id, user.id(), user.displayName(), "ASSIGNED", current.status(),
                current.status() == TicketStatus.OPEN ? TicketStatus.ASSIGNED : current.status(),
                "工单已指派", clock.instant()));
        auditService.recordSuccess(
                user, "TICKET", "TICKET_ASSIGNED", "TICKET", id, "工单已指派");
        return tickets.findById(id).orElseThrow();
    }

    @Transactional
    public void comment(String id, String body) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireRead(user);
        Ticket ticket = tickets.findById(id)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "工单不存在"));
        accessPolicy.requireVisible(user, ticket);
        tickets.addActivity(new TicketRepository.Activity(
                UUID.randomUUID().toString(), id, user.id(), user.displayName(), "COMMENTED", null, null, body.strip(), clock.instant()));
        auditService.recordSuccess(
                user, "TICKET", "TICKET_COMMENT_ADDED", "TICKET", id, "工单评论已添加");
    }

    @Transactional(readOnly = true)
    public List<TicketRepository.Category> categories() {
        return tickets.listCategories();
    }

    @Transactional(readOnly = true)
    public List<CategoryView> categoryViews() {
        return tickets.listCategories().stream()
                .map(category -> new CategoryView(
                        category.id(), category.code(), category.name(), category.description(),
                        category.defaultPriority(), category.targetMinutes()))
                .toList();
    }

    public record CategoryView(
            String id,
            String code,
            String name,
            String description,
            TicketPriority defaultPriority,
            int targetMinutes) {

        public CategoryView(
                String id, String code, String name, TicketPriority defaultPriority) {
            this(id, code, name, "", defaultPriority, 0);
        }
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard() {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        accessPolicy.requireRead(user);
        TicketRepository.TicketScope scope = accessPolicy.scope(user);
        Instant now = clock.instant();
        TicketRepository.DashboardCounts counts = tickets.dashboardCounts(
                scope, user.id(), user.departmentId(), now, now.minusSeconds(7 * 86400L));
        TicketRepository.TicketQuery recentQuery = new TicketRepository.TicketQuery(
                scope, user.id(), user.departmentId(), null, null, TicketQueue.ALL,
                now.plusSeconds(3600), "UPDATED_AT", "DESC", 0, 5);
        WorkspaceMode mode = workspaceMode(user);
        return new Dashboard(
                mode,
                scopeLabel(scope, mode),
                counts.openTickets(),
                counts.slaAtRiskTickets(),
                counts.unassignedTickets(),
                counts.assignedToMeTickets(),
                counts.waitingRequesterTickets(),
                counts.resolvedLast7Days(),
                tickets.dailyTrend(scope, user.id(), user.departmentId(), now.minusSeconds(6 * 86400L)),
                tickets.list(recentQuery));
    }

    @Transactional(readOnly = true)
    public List<Ticket> listForAgent(CurrentUser user, int limit) {
        accessPolicy.requireRead(user);
        Instant now = clock.instant();
        TicketRepository.TicketQuery query = new TicketRepository.TicketQuery(
                accessPolicy.scope(user), user.id(), user.departmentId(), null, null,
                TicketQueue.ALL, now.plusSeconds(3600), "UPDATED_AT", "DESC", 0,
                Math.min(Math.max(limit, 1), 20));
        return tickets.list(query);
    }

    @Transactional(readOnly = true)
    public Ticket getForAgent(CurrentUser user, String id) {
        accessPolicy.requireRead(user);
        Ticket ticket = tickets.findById(id)
                .orElseThrow(() -> ApiException.notFound("TICKET_NOT_FOUND", "工单不存在"));
        accessPolicy.requireVisible(user, ticket);
        return ticket;
    }

    private static String requestHash(CreateCommand command) {
        String canonical = command.title().strip() + '\n' + command.description().strip() + '\n'
                + command.categoryId() + '\n' + String.valueOf(command.priority());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record CreateCommand(
            String title, String description, String categoryId, TicketPriority priority) {
    }

    public record ServiceRequestTicketCommand(
            String serviceRequestId,
            String requestNo,
            String requesterId,
            String requesterName,
            String requesterDepartmentId,
            String subject,
            String justification,
            String categoryId,
            Instant targetDueAt) {
    }

    public record TicketDetail(Ticket ticket, List<TicketRepository.Activity> activities) {
    }

    public record Dashboard(
            WorkspaceMode workspaceMode,
            String scopeLabel,
            long openTickets,
            long slaAtRiskTickets,
            long unassignedTickets,
            long assignedToMeTickets,
            long waitingRequesterTickets,
            long resolvedLast7Days,
            List<TicketRepository.DailyTrend> dailyTrend,
            List<Ticket> recentTickets) {
    }

    public enum WorkspaceMode {
        EMPLOYEE,
        ENGINEER,
        LEAD_ENGINEER,
        ADMIN
    }

    private static WorkspaceMode workspaceMode(CurrentUser user) {
        if (user.hasRole("ADMIN")) {
            return WorkspaceMode.ADMIN;
        }
        if (user.hasPermission("TICKET_MANAGE_ALL")) {
            return WorkspaceMode.LEAD_ENGINEER;
        }
        if (user.hasRole("ENGINEER") || user.hasPermission("TICKET_MANAGE")) {
            return WorkspaceMode.ENGINEER;
        }
        return WorkspaceMode.EMPLOYEE;
    }

    private static String scopeLabel(
            TicketRepository.TicketScope scope, WorkspaceMode workspaceMode) {
        return switch (scope) {
            case ALL -> workspaceMode == WorkspaceMode.LEAD_ENGINEER ? "全组织工单" : "全局工单";
            case DEPARTMENT -> "本部门工单";
            case OWN -> "我的工单";
        };
    }

    private static boolean isServiceDeskEngineer(UserIdentity candidate) {
        return candidate.roles().contains("ENGINEER")
                || candidate.roles().contains("LEAD_ENGINEER");
    }
}
