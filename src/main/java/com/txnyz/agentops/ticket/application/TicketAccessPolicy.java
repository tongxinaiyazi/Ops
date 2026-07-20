package com.txnyz.agentops.ticket.application;

import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.ticket.domain.Ticket;
import org.springframework.stereotype.Component;

@Component
final class TicketAccessPolicy {

    void requireCreate(CurrentUser user) {
        if (user.hasRole("ADMIN") || user.hasPermission("TICKET_CREATE")) {
            return;
        }
        throw ApiException.forbidden("TICKET_CREATE_FORBIDDEN", "没有权限创建工单");
    }

    void requireRead(CurrentUser user) {
        if (user.hasRole("ADMIN")
                || user.hasPermission("TICKET_MANAGE_ALL")
                || user.hasPermission("TICKET_READ_OWN")
                || user.hasPermission("TICKET_READ_DEPARTMENT")) {
            return;
        }
        throw ApiException.forbidden("TICKET_READ_FORBIDDEN", "没有工单读取权限");
    }

    void requireQueue(CurrentUser user, TicketQueue queue) {
        requireRead(user);
        if (queue == TicketQueue.ALL || queue == TicketQueue.REQUESTED_BY_ME) {
            return;
        }
        if (user.hasRole("ADMIN")
                || user.hasPermission("TICKET_MANAGE_ALL")
                || user.hasPermission("TICKET_MANAGE")) {
            return;
        }
        throw ApiException.forbidden("TICKET_QUEUE_FORBIDDEN", "没有权限读取该工单队列");
    }

    TicketRepository.TicketScope scope(CurrentUser user) {
        if (user.hasRole("ADMIN") || user.hasPermission("TICKET_MANAGE_ALL")) {
            return TicketRepository.TicketScope.ALL;
        }
        if (user.hasPermission("TICKET_READ_DEPARTMENT")) {
            return TicketRepository.TicketScope.DEPARTMENT;
        }
        return TicketRepository.TicketScope.OWN;
    }

    void requireVisible(CurrentUser user, Ticket ticket) {
        if (user.hasRole("ADMIN")
                || user.hasPermission("TICKET_MANAGE_ALL")
                || ticket.isRequester(user.id())
                || (user.hasPermission("TICKET_READ_DEPARTMENT")
                        && ticket.belongsToDepartment(user.departmentId()))) {
            return;
        }
        throw ApiException.notFound("TICKET_NOT_FOUND", "工单不存在");
    }

    void requireManage(CurrentUser user, Ticket ticket) {
        if (user.hasRole("ADMIN")
                || user.hasPermission("TICKET_MANAGE_ALL")
                || (user.hasPermission("TICKET_MANAGE")
                        && ticket.belongsToDepartment(user.departmentId()))) {
            return;
        }
        throw ApiException.forbidden("TICKET_MANAGE_FORBIDDEN", "没有权限处理该工单");
    }
}
