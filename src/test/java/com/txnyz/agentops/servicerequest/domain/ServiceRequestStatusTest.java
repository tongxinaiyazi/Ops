package com.txnyz.agentops.servicerequest.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ServiceRequestStatusTest {

    @Test
    void approvalAndFulfillmentTransitionsAreExplicit() {
        assertThat(ServiceRequestStatus.PENDING_APPROVAL.canTransitionTo(ServiceRequestStatus.APPROVED)).isTrue();
        assertThat(ServiceRequestStatus.PENDING_APPROVAL.canTransitionTo(ServiceRequestStatus.REJECTED)).isTrue();
        assertThat(ServiceRequestStatus.PENDING_APPROVAL.canTransitionTo(ServiceRequestStatus.CANCELLED)).isTrue();
        assertThat(ServiceRequestStatus.APPROVED.canTransitionTo(ServiceRequestStatus.FULFILLING)).isTrue();
        assertThat(ServiceRequestStatus.APPROVED.canTransitionTo(ServiceRequestStatus.CANCELLED)).isTrue();
        assertThat(ServiceRequestStatus.FULFILLING.canTransitionTo(ServiceRequestStatus.COMPLETED)).isTrue();
    }

    @Test
    void terminalStatesCannotTransitionAndInFlightRequestCannotBeCancelled() {
        assertThat(ServiceRequestStatus.REJECTED.isTerminal()).isTrue();
        assertThat(ServiceRequestStatus.COMPLETED.isTerminal()).isTrue();
        assertThat(ServiceRequestStatus.CANCELLED.isTerminal()).isTrue();
        assertThat(ServiceRequestStatus.FULFILLING.isTerminal()).isFalse();
        assertThat(ServiceRequestStatus.FULFILLING.canTransitionTo(ServiceRequestStatus.CANCELLED)).isFalse();
        assertThat(ServiceRequestStatus.COMPLETED.canTransitionTo(ServiceRequestStatus.APPROVED)).isFalse();
    }
}
