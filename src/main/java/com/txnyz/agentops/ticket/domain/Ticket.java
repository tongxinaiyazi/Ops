package com.txnyz.agentops.ticket.domain;

import com.txnyz.agentops.shared.api.ApiException;
import java.time.Instant;

public record Ticket(
        String id,
        String ticketNo,
        String title,
        String description,
        String categoryId,
        String categoryName,
        TicketPriority priority,
        TicketStatus status,
        String requesterId,
        String requesterName,
        String requesterDepartmentId,
        String requesterDepartmentName,
        String assigneeId,
        String assigneeName,
        Instant slaDueAt,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public void requireTransition(TicketStatus target) {
        if (!status.canTransitionTo(target)) {
            throw ApiException.unprocessable(
                    "TICKET_TRANSITION_INVALID", "工单不能从 " + status + " 迁移到 " + target);
        }
    }

    public boolean isRequester(String userId) {
        return requesterId.equals(userId);
    }

    public boolean belongsToDepartment(String departmentId) {
        return requesterDepartmentId.equals(departmentId);
    }
}
