package com.txnyz.agentops.agent.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProposalIntentClassifierTest {

    @Test
    void classifiesExplicitTicketAndServiceRequestProposalIntents() {
        assertThat(ProposalIntentClassifier.classify("请帮我创建一张 VPN 工单"))
                .isEqualTo(ProposalIntentClassifier.Intent.TICKET);
        assertThat(ProposalIntentClassifier.classify("帮我提交一个软件许可证申请"))
                .isEqualTo(ProposalIntentClassifier.Intent.SERVICE_REQUEST);
        assertThat(ProposalIntentClassifier.classify("帮我生成软件许可证服务申请提案"))
                .isEqualTo(ProposalIntentClassifier.Intent.SERVICE_REQUEST);
    }

    @Test
    void readOnlyAndNegatedRequestsNeverForceAWriteProposal() {
        assertThat(ProposalIntentClassifier.classify("列出我的服务申请")).isNull();
        assertThat(ProposalIntentClassifier.classify("只回答问题，不要创建工单")).isNull();
        assertThat(ProposalIntentClassifier.classify("先不要提交服务申请，只说明需要哪些材料")).isNull();
        assertThat(ProposalIntentClassifier.classify("不要生成工单提案")).isNull();
        assertThat(ProposalIntentClassifier.classify("do not submit service request")).isNull();
        assertThat(ProposalIntentClassifier.classify("说明一次受控 Agent 创建工单提案时有哪些人工确认边界"))
                .isNull();
        assertThat(ProposalIntentClassifier.classify("这个工单提案需要哪些字段？")).isNull();
    }

    @Test
    void proposalOnlyWordingStillAllowsPreviewWithoutExecutingTheWrite() {
        assertThat(ProposalIntentClassifier.classify("只生成提案，先不要创建工单"))
                .isEqualTo(ProposalIntentClassifier.Intent.TICKET);
        assertThat(ProposalIntentClassifier.classify("不需要创建工单，只要一份提案"))
                .isEqualTo(ProposalIntentClassifier.Intent.TICKET);
        assertThat(ProposalIntentClassifier.classify("只生成服务申请提案，先不要提交服务申请"))
                .isEqualTo(ProposalIntentClassifier.Intent.SERVICE_REQUEST);
    }
}
