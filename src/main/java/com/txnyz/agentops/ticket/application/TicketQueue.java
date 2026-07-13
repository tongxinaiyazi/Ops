package com.txnyz.agentops.ticket.application;

/**
 * Server-defined work queue projections. Authorization is evaluated separately from the queue filter.
 */
public enum TicketQueue {
    ALL,
    REQUESTED_BY_ME,
    ASSIGNED_TO_ME,
    UNASSIGNED,
    SLA_RISK
}
