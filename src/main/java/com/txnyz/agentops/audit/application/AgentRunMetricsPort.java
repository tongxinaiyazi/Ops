package com.txnyz.agentops.audit.application;

import com.txnyz.agentops.shared.security.CurrentUser;
import java.time.Instant;

/** Supplies permission-aware Agent metrics without exposing an Agent Mapper. */
public interface AgentRunMetricsPort {

    RunCounts countTerminalRuns(CurrentUser user, Instant since);

    record RunCounts(long completedRuns, long terminalRuns) {

        public RunCounts {
            if (completedRuns < 0 || terminalRuns < 0 || completedRuns > terminalRuns) {
                throw new IllegalArgumentException("Invalid Agent run counts");
            }
        }
    }
}
