package com.txnyz.agentops.knowledge.application;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.knowledge.domain.DocumentVisibility;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class KnowledgeIndexWorkerTest {

    private static final KnowledgeRepository.IndexJob JOB = new KnowledgeRepository.IndexJob(
            "job-1", "version-1", "PROCESSING", 1, 5, "worker-1", Instant.parse("2026-07-11T08:02:00Z"));

    @Mock
    private KnowledgeIndexCoordinator coordinator;

    @Mock
    private KnowledgeRepository repository;

    @Mock
    private KnowledgeVectorPort vectorPort;

    private KnowledgeIndexWorker worker;

    @BeforeEach
    void setUp() {
        worker = new KnowledgeIndexWorker(coordinator, repository, vectorPort);
    }

    @Test
    void noPendingJobPerformsNoRepositoryOrVectorWork() {
        when(coordinator.claim(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.empty());

        worker.processNext();

        verify(repository, never()).findChunks(org.mockito.ArgumentMatchers.anyString());
        verify(vectorPort, never()).replaceVersion(org.mockito.ArgumentMatchers.anyList());
        verify(coordinator, never()).complete(org.mockito.ArgumentMatchers.any());
        verify(coordinator, never()).fail(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void successfulVectorReplacementCompletesTheClaimedJob() {
        List<KnowledgeRepository.Chunk> chunks = List.of(chunk());
        when(coordinator.claim(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.of(JOB));
        when(repository.findChunks(JOB.documentVersionId())).thenReturn(chunks);

        worker.processNext();

        verify(repository).findChunks(JOB.documentVersionId());
        verify(vectorPort).replaceVersion(chunks);
        verify(coordinator).complete(JOB);
        verify(coordinator, never()).fail(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void vectorDependencyFailureSchedulesTheClaimedJobForRetry() {
        List<KnowledgeRepository.Chunk> chunks = List.of(chunk());
        when(coordinator.claim(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.of(JOB));
        when(repository.findChunks(JOB.documentVersionId())).thenReturn(chunks);
        doThrow(new IllegalStateException("Milvus unavailable")).when(vectorPort).replaceVersion(chunks);

        worker.processNext();

        verify(coordinator, never()).complete(JOB);
        verify(coordinator).fail(JOB, "VECTOR_INDEX_FAILED");
    }

    @Test
    void chunkReadFailureAlsoSchedulesRetryWithoutCallingTheVectorStore() {
        when(coordinator.claim(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.of(JOB));
        when(repository.findChunks(JOB.documentVersionId()))
                .thenThrow(new IllegalStateException("MySQL unavailable"));

        worker.processNext();

        verify(vectorPort, never()).replaceVersion(org.mockito.ArgumentMatchers.anyList());
        verify(coordinator, never()).complete(JOB);
        verify(coordinator).fail(JOB, "VECTOR_INDEX_FAILED");
    }

    @Test
    void completionFailureDoesNotSilentlyLoseTheClaimedJob() {
        List<KnowledgeRepository.Chunk> chunks = List.of(chunk());
        when(coordinator.claim(org.mockito.ArgumentMatchers.anyString())).thenReturn(Optional.of(JOB));
        when(repository.findChunks(JOB.documentVersionId())).thenReturn(chunks);
        doThrow(new IllegalStateException("commit failed")).when(coordinator).complete(JOB);

        worker.processNext();

        verify(vectorPort).replaceVersion(chunks);
        verify(coordinator).fail(JOB, "VECTOR_INDEX_FAILED");
    }

    private static KnowledgeRepository.Chunk chunk() {
        return new KnowledgeRepository.Chunk(
                "chunk-1",
                "document-1",
                JOB.documentVersionId(),
                0,
                "VPN 排障内容",
                "sha256",
                null,
                "连接排查",
                8,
                "PENDING",
                "VPN 手册",
                1,
                DocumentVisibility.DEPARTMENT,
                "department-1",
                "manager-1");
    }
}
