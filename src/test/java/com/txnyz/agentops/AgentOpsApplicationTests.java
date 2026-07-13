package com.txnyz.agentops;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;

class AgentOpsApplicationTests {

    @Test
    void applicationIsMigratedToTheAgentOpsPackage() {
        assertThat(AgentOpsApplication.class.getPackageName()).isEqualTo("com.txnyz.agentops");
        assertThat(AgentOpsApplication.class).hasAnnotation(SpringBootApplication.class);
    }
}
