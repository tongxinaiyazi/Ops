package com.txnyz.agentops.knowledge.infrastructure.persistence;

import com.txnyz.agentops.knowledge.application.KnowledgeRepository;
import com.txnyz.agentops.knowledge.domain.KnowledgeDocument;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface KnowledgeMapper {

    int insertDocument(@Param("document") KnowledgeDocument document);

    int insertVersion(@Param("version") KnowledgeRepository.DocumentVersion version);

    KnowledgeDocument findDocument(@Param("id") String id);

    List<KnowledgeDocument> list(@Param("q") KnowledgeRepository.DocumentQuery query);

    long count(@Param("q") KnowledgeRepository.DocumentQuery query);

    KnowledgeRepository.DocumentVersion findLatestVersion(@Param("documentId") String documentId);

    int prepareDocument(
            @Param("documentId") String documentId,
            @Param("expectedVersion") long expectedVersion,
            @Param("now") Instant now);

    int prepareVersion(@Param("versionId") String versionId);

    int deleteDraftChunks(@Param("versionId") String versionId);

    int insertChunks(@Param("chunks") List<KnowledgeRepository.Chunk> chunks);

    int insertIndexJob(@Param("job") KnowledgeRepository.IndexJob job);

    KnowledgeRepository.IndexJob findClaimableJob(@Param("now") Instant now);

    int markJobRunning(
            @Param("jobId") String jobId,
            @Param("workerId") String workerId,
            @Param("leaseUntil") Instant leaseUntil);

    List<KnowledgeRepository.Chunk> findChunks(@Param("versionId") String versionId);

    int markChunksIndexed(@Param("versionId") String versionId);

    int markJobSucceeded(@Param("jobId") String jobId);

    int publishVersion(@Param("versionId") String versionId, @Param("now") Instant now);

    int publishDocument(@Param("versionId") String versionId, @Param("now") Instant now);

    int failJob(
            @Param("jobId") String jobId,
            @Param("state") String state,
            @Param("errorCode") String errorCode,
            @Param("message") String safeMessage,
            @Param("nextAttemptAt") Instant nextAttemptAt);

    int failVersion(@Param("versionId") String versionId);

    List<KnowledgeRepository.Chunk> findAuthorizedChunks(
            @Param("chunkIds") List<String> chunkIds,
            @Param("userId") String userId,
            @Param("departmentId") String departmentId,
            @Param("admin") boolean admin);
}
