package com.txnyz.agentops.knowledge.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KnowledgeIndexCoordinator {

    private final KnowledgeRepository repository;
    private final AuditService auditService;
    private final Clock clock;

    public KnowledgeIndexCoordinator(
            KnowledgeRepository repository, AuditService auditService, Clock clock) {
        this.repository = repository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public Optional<KnowledgeRepository.IndexJob> claim(String workerId) {
        Instant now = clock.instant();
        return repository.claimNextJob(workerId, now, now.plus(Duration.ofMinutes(2)));
    }

    @Transactional
    public void complete(KnowledgeRepository.IndexJob job) {
        repository.completeIndex(job, clock.instant());
        auditService.recordSystem(
                "KNOWLEDGE", "KNOWLEDGE_INDEX_COMPLETED", "KNOWLEDGE_VERSION",
                job.documentVersionId(), AuditOutcome.SUCCESS, null, "知识版本已完成索引并发布");
    }

    @Transactional
    public void fail(KnowledgeRepository.IndexJob job, String errorCode) {
        int attempts = job.attemptCount();
        boolean terminal = attempts >= job.maxAttempts();
        repository.failIndex(
                job,
                errorCode,
                "索引依赖暂时不可用",
                clock.instant().plusSeconds(Math.min(300, 10L * (1L << Math.min(attempts, 5)))),
                terminal);
        auditService.recordSystem(
                "KNOWLEDGE",
                terminal ? "KNOWLEDGE_INDEX_FAILED" : "KNOWLEDGE_INDEX_RETRY_SCHEDULED",
                "KNOWLEDGE_VERSION",
                job.documentVersionId(),
                AuditOutcome.FAILED,
                errorCode,
                terminal ? "知识版本索引失败" : "知识版本索引已安排重试");
    }
}
