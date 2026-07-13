package com.txnyz.agentops.ticket.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TicketStatusTest {

    @Test
    void transitionMatrixMatchesTheServiceDeskWorkflow() {
        Map<TicketStatus, Set<TicketStatus>> expected = Map.of(
                TicketStatus.OPEN,
                EnumSet.of(TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, TicketStatus.CANCELLED),
                TicketStatus.ASSIGNED,
                EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.CANCELLED),
                TicketStatus.IN_PROGRESS,
                EnumSet.of(TicketStatus.WAITING_REQUESTER, TicketStatus.RESOLVED, TicketStatus.CANCELLED),
                TicketStatus.WAITING_REQUESTER,
                EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.CANCELLED),
                TicketStatus.RESOLVED,
                EnumSet.of(TicketStatus.IN_PROGRESS, TicketStatus.CLOSED),
                TicketStatus.CLOSED,
                EnumSet.noneOf(TicketStatus.class),
                TicketStatus.CANCELLED,
                EnumSet.noneOf(TicketStatus.class));

        for (TicketStatus source : TicketStatus.values()) {
            for (TicketStatus target : TicketStatus.values()) {
                assertThat(source.canTransitionTo(target))
                        .as("transition from %s to %s", source, target)
                        .isEqualTo(expected.get(source).contains(target));
            }
        }
    }
}
