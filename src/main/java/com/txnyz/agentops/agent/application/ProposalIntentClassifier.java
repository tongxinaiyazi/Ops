package com.txnyz.agentops.agent.application;

import java.util.Locale;
import java.util.regex.Pattern;

final class ProposalIntentClassifier {

    private static final String ACTION = "(创建|新建|提交|生成|准备|拟定)";
    private static final String NEGATION = "(不要|无需|不需要)";
    private static final String SERVICE_REQUEST_SUBJECT =
            "(服务申请|软件许可|软件许可证申请|软件授权申请|权限申请|设备申请|入职准备)";

    private static final Pattern SERVICE_REQUEST_SUBJECT_PATTERN = Pattern.compile(SERVICE_REQUEST_SUBJECT);
    private static final Pattern INFORMATIONAL_REQUEST = Pattern.compile(
            "(?s)^\\s*(请)?(说明|解释|介绍|列出|查询|查看|分析|告诉我|什么是|为什么|为何|如何|怎么).*");
    private static final Pattern REQUESTED_PROPOSAL = Pattern.compile(
            "(?s)(.*(生成|创建|准备|拟定).{0,12}提案.*"
                    + "|.*提案.{0,12}(生成|创建|准备|拟定).*"
                    + "|.*(只要|仅要|只需要|仅需要|给我).{0,8}提案.*)");
    private static final Pattern NEGATED_PROPOSAL = Pattern.compile(
            "(?s).*" + NEGATION
                    + "(?:.{0,3}提案|.{0,2}(生成|创建|准备|拟定).{0,4}提案).*");
    private static final Pattern NEGATED_SERVICE_REQUEST = Pattern.compile(
            "(?s)(.*" + NEGATION + ".{0,8}" + ACTION + ".{0,16}" + SERVICE_REQUEST_SUBJECT + ".*"
                    + "|.*" + SERVICE_REQUEST_SUBJECT + ".{0,16}" + NEGATION + ".{0,8}" + ACTION + ".*)");
    private static final Pattern REQUESTED_SERVICE_REQUEST = Pattern.compile(
            "(?s)(.*" + ACTION + ".{0,16}" + SERVICE_REQUEST_SUBJECT + ".*"
                    + "|.*" + SERVICE_REQUEST_SUBJECT + ".{0,16}" + ACTION + ".*)");
    private static final Pattern NEGATED_TICKET = Pattern.compile(
            "(?s)(.*" + NEGATION + ".{0,8}" + ACTION + ".{0,12}工单.*"
                    + "|.*工单.{0,12}" + NEGATION + ".{0,8}" + ACTION + ".*)");
    private static final Pattern REQUESTED_TICKET = Pattern.compile(
            "(?s)(.*" + ACTION + ".{0,12}工单.*|.*工单.{0,12}" + ACTION + ".*)");

    private ProposalIntentClassifier() {
    }

    static Intent classify(String message) {
        String normalized = message.toLowerCase(Locale.ROOT);
        boolean serviceRequestSubject = containsServiceRequestSubject(normalized);

        if (INFORMATIONAL_REQUEST.matcher(normalized).matches()) {
            return null;
        }
        if (NEGATED_PROPOSAL.matcher(normalized).matches()) {
            return null;
        }
        boolean proposalRequested = REQUESTED_PROPOSAL.matcher(normalized).matches();
        if (serviceRequestSubject && proposalRequested) {
            return Intent.SERVICE_REQUEST;
        }
        if (serviceRequestSubject && isNegatedServiceRequest(normalized)) {
            return null;
        }
        if (serviceRequestSubject
                && (REQUESTED_SERVICE_REQUEST.matcher(normalized).matches()
                        || normalized.contains("submit service request"))) {
            return Intent.SERVICE_REQUEST;
        }
        if (proposalRequested) {
            return Intent.TICKET;
        }
        if (NEGATED_TICKET.matcher(normalized).matches()
                || normalized.contains("do not create ticket")
                || normalized.contains("don't create ticket")) {
            return null;
        }
        if (REQUESTED_TICKET.matcher(normalized).matches()
                || normalized.contains("create ticket")) {
            return Intent.TICKET;
        }
        return null;
    }

    private static boolean containsServiceRequestSubject(String message) {
        return SERVICE_REQUEST_SUBJECT_PATTERN.matcher(message).find()
                || message.contains("onboarding request")
                || message.contains("access request")
                || message.contains("service request");
    }

    private static boolean isNegatedServiceRequest(String message) {
        return NEGATED_SERVICE_REQUEST.matcher(message).matches()
                || message.contains("do not submit service request")
                || message.contains("don't submit service request")
                || message.contains("do not create service request")
                || message.contains("don't create service request");
    }

    enum Intent {
        TICKET("propose_create_ticket"),
        SERVICE_REQUEST("propose_service_request");

        private final String toolName;

        Intent(String toolName) {
            this.toolName = toolName;
        }

        String toolName() {
            return toolName;
        }
    }
}
