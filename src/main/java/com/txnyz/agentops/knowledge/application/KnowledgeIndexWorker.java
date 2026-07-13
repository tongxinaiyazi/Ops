package com.txnyz.agentops.knowledge.application;

import java.lang.management.ManagementFactory;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
final class KnowledgeIndexWorker {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIndexWorker.class);

    private final KnowledgeIndexCoordinator coordinator;
    private final KnowledgeRepository repository;
    private final KnowledgeVectorPort vectorPort;
    private final String workerId = ManagementFactory.getRuntimeMXBean().getName() + '-' + UUID.randomUUID();

    KnowledgeIndexWorker(
            KnowledgeIndexCoordinator coordinator,
            KnowledgeRepository repository,
            KnowledgeVectorPort vectorPort) {
        this.coordinator = coordinator;
        this.repository = repository;
        this.vectorPort = vectorPort;
    }

    @Scheduled(fixedDelayString = "${agentops.rag.index-poll-interval:5s}")
    void processNext() {
        coordinator.claim(workerId).ifPresent(job -> {
            try {
                vectorPort.replaceVersion(repository.findChunks(job.documentVersionId()));
                coordinator.complete(job);
            } catch (RuntimeException exception) {
                log.warn("Knowledge index job failed, jobId={}, code=VECTOR_INDEX_FAILED", job.id());
                coordinator.fail(job, "VECTOR_INDEX_FAILED");
            }
        });
    }
}
