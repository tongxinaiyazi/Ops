package com.txnyz.agentops.servicerequest.domain;

import java.util.EnumSet;
import java.util.Set;

public enum ServiceRequestStatus {
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    FULFILLING,
    COMPLETED,
    CANCELLED;

    private static final Set<ServiceRequestStatus> TERMINAL =
            EnumSet.of(REJECTED, COMPLETED, CANCELLED);

    public boolean canTransitionTo(ServiceRequestStatus target) {
        return switch (this) {
            case PENDING_APPROVAL -> target == APPROVED || target == REJECTED || target == CANCELLED;
            case APPROVED -> target == FULFILLING || target == CANCELLED;
            case FULFILLING -> target == COMPLETED;
            case REJECTED, COMPLETED, CANCELLED -> false;
        };
    }

    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }
}
