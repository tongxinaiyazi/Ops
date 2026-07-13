package com.txnyz.agentops.ticket.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.txnyz.agentops.shared.api.ApiException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TicketTest {

    @Test
    void acceptsAValidDomainTransition() {
        Ticket ticket = ticket(TicketStatus.OPEN);

        assertThatCode(() -> ticket.requireTransition(TicketStatus.IN_PROGRESS))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsAnInvalidDomainTransitionWithStableProblemSemantics() {
        Ticket ticket = ticket(TicketStatus.CLOSED);

        assertThatThrownBy(() -> ticket.requireTransition(TicketStatus.IN_PROGRESS))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
                    assertThat(exception.code()).isEqualTo("TICKET_TRANSITION_INVALID");
                });
    }

    @Test
    void evaluatesRequesterAndDepartmentScopeFromImmutableIdentityFields() {
        Ticket ticket = ticket(TicketStatus.OPEN);

        assertThat(ticket.isRequester("requester-1")).isTrue();
        assertThat(ticket.isRequester("requester-2")).isFalse();
        assertThat(ticket.belongsToDepartment("department-1")).isTrue();
        assertThat(ticket.belongsToDepartment("department-2")).isFalse();
    }

    private static Ticket ticket(TicketStatus status) {
        Instant now = Instant.parse("2026-01-02T03:04:05Z");
        return new Ticket(
                "ticket-1",
                "INC-2026-000001",
                "VPN authentication failed",
                "Cannot connect to the corporate VPN",
                "category-1",
                "Network",
                TicketPriority.HIGH,
                status,
                "requester-1",
                "Requester",
                "department-1",
                "IT",
                null,
                null,
                now.plusSeconds(3600),
                null,
                now,
                now,
                0);
    }
}
