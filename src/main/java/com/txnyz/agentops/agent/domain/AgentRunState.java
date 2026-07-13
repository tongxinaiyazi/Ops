package com.txnyz.agentops.agent.domain;

public enum AgentRunState {
    QUEUED,
    RUNNING,
    WAITING_CONFIRMATION,
    COMPLETED,
    FAILED,
    CANCELLED,
    TIMED_OUT
}
