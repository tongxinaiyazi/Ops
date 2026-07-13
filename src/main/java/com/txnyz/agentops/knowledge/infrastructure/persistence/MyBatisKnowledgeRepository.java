package com.txnyz.agentops.knowledge.infrastructure.persistence;

import com.txnyz.agentops.knowledge.application.KnowledgeRepository;
import com.txnyz.agentops.knowledge.domain.KnowledgeDocument;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class MyBatisKnowledgeRepository implements KnowledgeRepository {

    private final KnowledgeMapper mapper;

    MyBatisKnowledgeRepository(KnowledgeMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void insertDocument(KnowledgeDocument document, DocumentVersion version) {
        mapper.insertDocument(document);
        mapper.insertVersion(version);
    }

    @Override
    public Optional<KnowledgeDocument> findDocument(String id) {
        return Optional.ofNullable(mapper.findDocument(id));
    }

    @Override
    public List<KnowledgeDocument> list(DocumentQuery query) {
        return mapper.list(query);
    }

    @Override
    public long count(DocumentQuery query) {
        return mapper.count(query);
    }

    @Override
    public Optional<DocumentVersion> findLatestVersion(String documentId) {
        return Optional.ofNullable(mapper.findLatestVersion(documentId));
    }

    @Override
    public boolean prepareIndex(String documentId, String versionId, long expectedVersion, Instant now) {
        if (mapper.prepareDocument(documentId, expectedVersion, now) != 1) {
            return false;
        }
        return mapper.prepareVersion(versionId) == 1;
    }

    @Override
    public void replaceChunks(String documentId, String versionId, List<Chunk> chunks) {
        mapper.deleteDraftChunks(versionId);
        if (!chunks.isEmpty()) {
            mapper.insertChunks(chunks);
        }
    }

    @Override
    public void insertIndexJob(IndexJob job) {
        mapper.insertIndexJob(job);
    }

    @Override
    public Optional<IndexJob> claimNextJob(String workerId, Instant now, Instant leaseUntil) {
        IndexJob job = mapper.findClaimableJob(now);
        if (job == null || mapper.markJobRunning(job.id(), workerId, leaseUntil) != 1) {
            return Optional.empty();
        }
        return Optional.of(new IndexJob(
                job.id(), job.documentVersionId(), "RUNNING", job.attemptCount() + 1,
                job.maxAttempts(), workerId, leaseUntil));
    }

    @Override
    public List<Chunk> findChunks(String versionId) {
        return mapper.findChunks(versionId);
    }

    @Override
    public void completeIndex(IndexJob job, Instant now) {
        mapper.markChunksIndexed(job.documentVersionId());
        mapper.publishVersion(job.documentVersionId(), now);
        mapper.publishDocument(job.documentVersionId(), now);
        mapper.markJobSucceeded(job.id());
    }

    @Override
    public void failIndex(
            IndexJob job, String errorCode, String safeMessage, Instant nextAttemptAt, boolean terminal) {
        mapper.failJob(job.id(), terminal ? "FAILED" : "RETRY", errorCode, safeMessage, nextAttemptAt);
        if (terminal) {
            mapper.failVersion(job.documentVersionId());
        }
    }

    @Override
    public List<Chunk> findAuthorizedChunks(List<String> chunkIds, CurrentUser user) {
        if (chunkIds.isEmpty()) {
            return List.of();
        }
        return mapper.findAuthorizedChunks(
                chunkIds, user.id(), user.departmentId(), user.hasRole("ADMIN"));
    }
}
