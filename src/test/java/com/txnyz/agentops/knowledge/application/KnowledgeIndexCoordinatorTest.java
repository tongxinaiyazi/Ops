package com.txnyz.agentops.knowledge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.audit.domain.AuditOutcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class KnowledgeIndexCoordinatorTest {

    private static final Instant NOW = Instant.parse("2026-07-11T08:00:00Z");

    @Mock
    private KnowledgeRepository repository;

    @Mock
    private AuditService auditService;

    @Captor
    private ArgumentCaptor<Instant> nextAttemptCaptor;

    private KnowledgeIndexCoordinator coordinator;

    @BeforeEach
    void setUp() {
        coordinator = new KnowledgeIndexCoordinator(
                repository, auditService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void claimUsesAStableTwoMinuteLeaseFromTheCurrentClock() {
        KnowledgeRepository.IndexJob job = job(1, 5);
        when(repository.claimNextJob("worker-1", NOW, NOW.plus(Duration.ofMinutes(2))))
                .thenReturn(Optional.of(job));

        Optional<KnowledgeRepository.IndexJob> claimed = coordinator.claim("worker-1");

        assertThat(claimed).contains(job);
        verify(repository).claimNextJob("worker-1", NOW, NOW.plus(Duration.ofMinutes(2)));
    }

    @Test
    void completePublishesTheVersionAndRecordsASuccessfulSystemAudit() {
        KnowledgeRepository.IndexJob job = job(1, 5);

        coordinator.complete(job);

        verify(repository).completeIndex(job, NOW);
        verify(auditService).recordSystem(
                eq("KNOWLEDGE"),
                eq("KNOWLEDGE_INDEX_COMPLETED"),
                eq("KNOWLEDGE_VERSION"),
                eq(job.documentVersionId()),
                eq(AuditOutcome.SUCCESS),
                eq(null),
                anyString());
    }

    @Test
    void nonTerminalFailureUsesExponentialBackoffAndSchedulesRetry() {
        KnowledgeRepository.IndexJob job = job(3, 5);

        coordinator.fail(job, "VECTOR_INDEX_FAILED");

        verify(repository).failIndex(
                eq(job),
                eq("VECTOR_INDEX_FAILED"),
                anyString(),
                nextAttemptCaptor.capture(),
                eq(false));
        assertThat(nextAttemptCaptor.getValue()).isEqualTo(NOW.plusSeconds(80));
        verify(auditService).recordSystem(
                eq("KNOWLEDGE"),
                eq("KNOWLEDGE_INDEX_RETRY_SCHEDULED"),
                eq("KNOWLEDGE_VERSION"),
                eq(job.documentVersionId()),
                eq(AuditOutcome.FAILED),
                eq("VECTOR_INDEX_FAILED"),
                anyString());
    }

    @Test
    void retryBackoffIsCappedAtFiveMinutes() {
        KnowledgeRepository.IndexJob job = job(6, 8);

        coordinator.fail(job, "VECTOR_INDEX_FAILED");

        verify(repository).failIndex(
                eq(job),
                eq("VECTOR_INDEX_FAILED"),
                anyString(),
                nextAttemptCaptor.capture(),
                eq(false));
        assertThat(nextAttemptCaptor.getValue()).isEqualTo(NOW.plusSeconds(300));
    }

    @Test
    void reachingMaximumAttemptsMarksJobTerminalAndAuditsPermanentFailure() {
        KnowledgeRepository.IndexJob job = job(5, 5);

        coordinator.fail(job, "VECTOR_INDEX_FAILED");

        verify(repository).failIndex(
                eq(job),
                eq("VECTOR_INDEX_FAILED"),
                anyString(),
                nextAttemptCaptor.capture(),
                eq(true));
        assertThat(nextAttemptCaptor.getValue()).isEqualTo(NOW.plusSeconds(300));
        verify(auditService).recordSystem(
                eq("KNOWLEDGE"),
                eq("KNOWLEDGE_INDEX_FAILED"),
                eq("KNOWLEDGE_VERSION"),
                eq(job.documentVersionId()),
                eq(AuditOutcome.FAILED),
                eq("VECTOR_INDEX_FAILED"),
                anyString());
    }

    private static KnowledgeRepository.IndexJob job(int attemptCount, int maxAttempts) {
        return new KnowledgeRepository.IndexJob(
                "job-1",
                "version-1",
                "PROCESSING",
                attemptCount,
                maxAttempts,
                "worker-1",
                NOW.plusSeconds(120));
    }
}
