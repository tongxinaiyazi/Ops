package com.txnyz.agentops.knowledge.application;

import com.txnyz.agentops.knowledge.domain.DocumentVisibility;
import com.txnyz.agentops.knowledge.domain.KnowledgeDocument;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface KnowledgeRepository {

    void insertDocument(KnowledgeDocument document, DocumentVersion version);

    Optional<KnowledgeDocument> findDocument(String id);

    List<KnowledgeDocument> list(DocumentQuery query);

    long count(DocumentQuery query);

    Optional<DocumentVersion> findLatestVersion(String documentId);

    boolean prepareIndex(String documentId, String versionId, long expectedVersion, Instant now);

    void replaceChunks(String documentId, String versionId, List<Chunk> chunks);

    void insertIndexJob(IndexJob job);

    Optional<IndexJob> claimNextJob(String workerId, Instant now, Instant leaseUntil);

    List<Chunk> findChunks(String versionId);

    void completeIndex(IndexJob job, Instant now);

    void failIndex(IndexJob job, String errorCode, String safeMessage, Instant nextAttemptAt, boolean terminal);

    List<Chunk> findAuthorizedChunks(List<String> chunkIds, CurrentUser user);

    record DocumentVersion(
            String id,
            String documentId,
            int versionNo,
            String originalFilename,
            String mediaType,
            String contentSha256,
            String contentText,
            String state,
            String createdBy,
            Instant createdAt) {
    }

    record Chunk(
            String id,
            String documentId,
            String versionId,
            int chunkNo,
            String content,
            String contentSha256,
            Integer pageNumber,
            String sectionPath,
            int tokenCount,
            String vectorState,
            String documentTitle,
            int versionNo,
            DocumentVisibility visibility,
            String departmentId,
            String ownerId) {
    }

    record IndexJob(
            String id,
            String documentVersionId,
            String state,
            int attemptCount,
            int maxAttempts,
            String leaseOwner,
            Instant leaseExpiresAt) {
    }

    record DocumentQuery(
            boolean manageAll,
            boolean manager,
            String userId,
            String departmentId,
            String status,
            String keyword,
            int offset,
            int limit) {

        public DocumentQuery(
                boolean manageAll,
                String userId,
                String departmentId,
                String status,
                String keyword,
                int offset,
                int limit) {
            this(manageAll, manageAll, userId, departmentId, status, keyword, offset, limit);
        }
    }
}
