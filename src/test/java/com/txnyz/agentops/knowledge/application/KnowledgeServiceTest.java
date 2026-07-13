package com.txnyz.agentops.knowledge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.knowledge.domain.DocumentVisibility;
import com.txnyz.agentops.knowledge.domain.KnowledgeDocument;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class KnowledgeServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-11T08:00:00Z");
    private static final CurrentUser MANAGER = new CurrentUser(
            "manager-1",
            "knowledge-manager",
            "知识管理员",
            "department-1",
            Set.of("ENGINEER"),
            Set.of("KNOWLEDGE_MANAGE", "KNOWLEDGE_READ"),
            0);
    private static final CurrentUser EMPLOYEE = new CurrentUser(
            "employee-1",
            "employee",
            "普通员工",
            "department-1",
            Set.of("EMPLOYEE"),
            Set.of("KNOWLEDGE_READ"),
            0);

    @Mock
    private KnowledgeRepository repository;

    @Mock
    private CurrentUserProvider currentUserProvider;

    @Mock
    private AuditService auditService;

    @Captor
    private ArgumentCaptor<KnowledgeDocument> documentCaptor;

    @Captor
    private ArgumentCaptor<KnowledgeRepository.DocumentVersion> versionCaptor;

    @Captor
    private ArgumentCaptor<KnowledgeRepository.DocumentQuery> queryCaptor;

    @Captor
    private ArgumentCaptor<List<KnowledgeRepository.Chunk>> chunksCaptor;

    @Captor
    private ArgumentCaptor<KnowledgeRepository.IndexJob> jobCaptor;

    private KnowledgeService service;

    @BeforeEach
    void setUp() {
        service = new KnowledgeService(
                repository,
                currentUserProvider,
                auditService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void managerCreatesTrimmedDepartmentDraftWithImmutableFirstVersion() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(repository.findDocument(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(Optional.empty());
        KnowledgeService.CreateCommand command = new KnowledgeService.CreateCommand(
                "  VPN 排障手册  ",
                "  vpn.txt  ",
                "  先检查网络，再重试连接。  ",
                DocumentVisibility.DEPARTMENT);

        KnowledgeDocument created = service.create(command);

        verify(repository).insertDocument(documentCaptor.capture(), versionCaptor.capture());
        KnowledgeDocument document = documentCaptor.getValue();
        KnowledgeRepository.DocumentVersion version = versionCaptor.getValue();
        assertThat(created).isEqualTo(document);
        assertThat(document.id()).isNotBlank();
        assertThat(document.title()).isEqualTo("VPN 排障手册");
        assertThat(document.ownerId()).isEqualTo(MANAGER.id());
        assertThat(document.ownerName()).isEqualTo(MANAGER.displayName());
        assertThat(document.departmentId()).isEqualTo(MANAGER.departmentId());
        assertThat(document.visibility()).isEqualTo(DocumentVisibility.DEPARTMENT);
        assertThat(document.status()).isEqualTo("DRAFT");
        assertThat(document.activeVersionId()).isNull();
        assertThat(document.createdAt()).isEqualTo(NOW);
        assertThat(document.updatedAt()).isEqualTo(NOW);
        assertThat(document.version()).isZero();

        assertThat(version.id()).isNotBlank();
        assertThat(version.documentId()).isEqualTo(document.id());
        assertThat(version.versionNo()).isEqualTo(1);
        assertThat(version.originalFilename()).isEqualTo("vpn.txt");
        assertThat(version.mediaType()).isEqualTo("text/plain");
        assertThat(version.contentText()).isEqualTo("先检查网络，再重试连接。");
        assertThat(version.contentSha256()).isEqualTo(KnowledgeService.sha256(command.content()));
        assertThat(version.state()).isEqualTo("DRAFT");
        assertThat(version.createdBy()).isEqualTo(MANAGER.id());
        assertThat(version.createdAt()).isEqualTo(NOW);
        verify(auditService).recordSuccess(
                eq(MANAGER),
                eq("KNOWLEDGE"),
                eq("KNOWLEDGE_DOCUMENT_CREATED"),
                eq("KNOWLEDGE_DOCUMENT"),
                eq(document.id()),
                anyString());
    }

    @Test
    void organizationDocumentDoesNotPersistAnAccidentalDepartmentRestriction() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(repository.findDocument(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(Optional.empty());

        service.create(new KnowledgeService.CreateCommand(
                "公共手册", "public.txt", "公共知识", DocumentVisibility.ORGANIZATION));

        verify(repository).insertDocument(documentCaptor.capture(), versionCaptor.capture());
        assertThat(documentCaptor.getValue().departmentId()).isNull();
    }

    @Test
    void userWithoutKnowledgeManagementPermissionCannotCreateDocuments() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);

        assertThatThrownBy(() -> service.create(new KnowledgeService.CreateCommand(
                "手册", "manual.txt", "内容", DocumentVisibility.PRIVATE)))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("KNOWLEDGE_MANAGE_FORBIDDEN");
                });

        verify(repository, never()).insertDocument(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(auditService, never()).recordSuccess(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void listNormalizesFiltersAndKeepsAnOrdinaryUserInsideTheirAuthorizedScope() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(EMPLOYEE);
        when(repository.list(org.mockito.ArgumentMatchers.any())).thenReturn(List.of(draftDocument()));
        when(repository.count(org.mockito.ArgumentMatchers.any())).thenReturn(1L);

        PageResponse<KnowledgeDocument> result = service.list(2, 25, "DRAFT", "  VPN  ");

        assertThat(result.items()).containsExactly(draftDocument());
        assertThat(result.page()).isEqualTo(2);
        assertThat(result.size()).isEqualTo(25);
        assertThat(result.total()).isEqualTo(1);
        verify(repository).list(queryCaptor.capture());
        KnowledgeRepository.DocumentQuery query = queryCaptor.getValue();
        assertThat(query.manageAll()).isFalse();
        assertThat(query.manager()).isFalse();
        assertThat(query.userId()).isEqualTo(EMPLOYEE.id());
        assertThat(query.departmentId()).isEqualTo(EMPLOYEE.departmentId());
        assertThat(query.status()).isEqualTo("DRAFT");
        assertThat(query.keyword()).isEqualTo("VPN");
        assertThat(query.offset()).isEqualTo(50);
        assertThat(query.limit()).isEqualTo(25);
    }

    @Test
    void knowledgeManagerReceivesOwnerManagedScopeInsteadOfGlobalScope() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(repository.list(org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
        when(repository.count(org.mockito.ArgumentMatchers.any())).thenReturn(0L);

        service.list(0, 20, null, "   ");

        verify(repository).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().manageAll()).isFalse();
        assertThat(queryCaptor.getValue().manager()).isTrue();
        assertThat(queryCaptor.getValue().keyword()).isNull();
    }

    @Test
    void listRequiresExplicitKnowledgeReadPermissionBeforeQueryingPersistence() {
        CurrentUser unauthorized = new CurrentUser(
                "user-2", "unauthorized", "无权限用户", "department-1",
                Set.of("EMPLOYEE"), Set.of(), 0);
        when(currentUserProvider.requireCurrentUser()).thenReturn(unauthorized);

        assertThatThrownBy(() -> service.list(0, 20, null, null))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("KNOWLEDGE_READ_FORBIDDEN");
                });
        verify(repository, never()).list(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void ownerCanRequestPublishAndChunksAreDeterministicOverlappingSnapshots() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        KnowledgeDocument document = draftDocument();
        String content = "A".repeat(1_000);
        KnowledgeRepository.DocumentVersion version = version(content);
        when(repository.findDocument(document.id())).thenReturn(Optional.of(document));
        when(repository.findLatestVersion(document.id())).thenReturn(Optional.of(version));
        when(repository.prepareIndex(document.id(), version.id(), document.version(), NOW)).thenReturn(true);

        String jobId = service.requestPublish(document.id(), document.version());

        assertThat(jobId).isNotBlank();
        verify(repository).replaceChunks(eq(document.id()), eq(version.id()), chunksCaptor.capture());
        List<KnowledgeRepository.Chunk> chunks = chunksCaptor.getValue();
        assertThat(chunks).hasSize(2);
        assertThat(chunks).extracting(KnowledgeRepository.Chunk::chunkNo).containsExactly(0, 1);
        assertThat(chunks).extracting(KnowledgeRepository.Chunk::content)
                .containsExactly("A".repeat(900), "A".repeat(220));
        assertThat(chunks).extracting(KnowledgeRepository.Chunk::tokenCount).containsExactly(450, 110);
        assertThat(chunks).extracting(KnowledgeRepository.Chunk::vectorState)
                .containsOnly("PENDING");
        assertThat(chunks).extracting(KnowledgeRepository.Chunk::id)
                .allSatisfy(id -> assertThat(id)
                        .matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
        assertThat(chunks.get(0).contentSha256()).isEqualTo(KnowledgeService.sha256(chunks.get(0).content()));
        assertThat(chunks.get(1).contentSha256()).isEqualTo(KnowledgeService.sha256(chunks.get(1).content()));
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.documentId()).isEqualTo(document.id());
            assertThat(chunk.versionId()).isEqualTo(version.id());
            assertThat(chunk.documentTitle()).isEqualTo(document.title());
            assertThat(chunk.versionNo()).isEqualTo(version.versionNo());
            assertThat(chunk.visibility()).isEqualTo(document.visibility());
            assertThat(chunk.departmentId()).isEqualTo(document.departmentId());
            assertThat(chunk.ownerId()).isEqualTo(document.ownerId());
        });

        verify(repository).insertIndexJob(jobCaptor.capture());
        KnowledgeRepository.IndexJob job = jobCaptor.getValue();
        assertThat(job.id()).isEqualTo(jobId);
        assertThat(job.documentVersionId()).isEqualTo(version.id());
        assertThat(job.state()).isEqualTo("PENDING");
        assertThat(job.attemptCount()).isZero();
        assertThat(job.maxAttempts()).isEqualTo(5);
        assertThat(job.leaseOwner()).isNull();
        assertThat(job.leaseExpiresAt()).isNull();
        verify(auditService).recordSuccess(
                eq(MANAGER),
                eq("KNOWLEDGE"),
                eq("KNOWLEDGE_INDEX_REQUESTED"),
                eq("KNOWLEDGE_DOCUMENT"),
                eq(document.id()),
                anyString());
    }

    @Test
    void nonAdminManagerCannotPublishAnotherUsersDocument() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        KnowledgeDocument foreignDocument = new KnowledgeDocument(
                "document-foreign",
                "财务手册",
                "other-owner",
                "其他管理员",
                "department-2",
                DocumentVisibility.DEPARTMENT,
                "DRAFT",
                null,
                null,
                null,
                NOW.minusSeconds(60),
                NOW.minusSeconds(60),
                1);
        when(repository.findDocument(foreignDocument.id())).thenReturn(Optional.of(foreignDocument));

        assertThatThrownBy(() -> service.requestPublish(foreignDocument.id(), 1))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(403);
                    assertThat(exception.code()).isEqualTo("DOCUMENT_PUBLISH_FORBIDDEN");
                });

        verify(repository, never()).findLatestVersion(foreignDocument.id());
        verify(repository, never()).prepareIndex(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void missingDocumentIsReportedWithoutLeakingAnyFurtherRepositoryState() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        when(repository.findDocument("missing-document")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requestPublish("missing-document", 0))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(404);
                    assertThat(exception.code()).isEqualTo("DOCUMENT_NOT_FOUND");
                });

        verify(repository, never()).findLatestVersion(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void activePublishedVersionCannotBeSubmittedAgain() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        KnowledgeDocument published = new KnowledgeDocument(
                "document-1",
                "VPN 手册",
                MANAGER.id(),
                MANAGER.displayName(),
                MANAGER.departmentId(),
                DocumentVisibility.DEPARTMENT,
                "PUBLISHED",
                "version-1",
                1,
                NOW,
                NOW.minusSeconds(60),
                NOW,
                2);
        when(repository.findDocument(published.id())).thenReturn(Optional.of(published));

        assertThatThrownBy(() -> service.requestPublish(published.id(), published.version()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(409);
                    assertThat(exception.code()).isEqualTo("DOCUMENT_ALREADY_PUBLISHED");
                });

        verify(repository, never()).findLatestVersion(published.id());
    }

    @Test
    void optimisticLockConflictPreventsChunkAndJobCreation() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        KnowledgeDocument document = draftDocument();
        KnowledgeRepository.DocumentVersion version = version("有效内容");
        when(repository.findDocument(document.id())).thenReturn(Optional.of(document));
        when(repository.findLatestVersion(document.id())).thenReturn(Optional.of(version));
        when(repository.prepareIndex(document.id(), version.id(), document.version(), NOW)).thenReturn(false);

        assertThatThrownBy(() -> service.requestPublish(document.id(), document.version()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(409);
                    assertThat(exception.code()).isEqualTo("DOCUMENT_VERSION_CONFLICT");
                });

        verify(repository, never()).replaceChunks(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyList());
        verify(repository, never()).insertIndexJob(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void emptyLatestVersionIsRejectedBeforeCreatingChunksOrAnIndexJob() {
        when(currentUserProvider.requireCurrentUser()).thenReturn(MANAGER);
        KnowledgeDocument document = draftDocument();
        KnowledgeRepository.DocumentVersion version = version(" \r\n ");
        when(repository.findDocument(document.id())).thenReturn(Optional.of(document));
        when(repository.findLatestVersion(document.id())).thenReturn(Optional.of(version));
        when(repository.prepareIndex(document.id(), version.id(), document.version(), NOW)).thenReturn(true);

        assertThatThrownBy(() -> service.requestPublish(document.id(), document.version()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status().value()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("DOCUMENT_EMPTY");
                });

        verify(repository, never()).replaceChunks(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyList());
        verify(repository, never()).insertIndexJob(org.mockito.ArgumentMatchers.any());
    }

    private static KnowledgeDocument draftDocument() {
        return new KnowledgeDocument(
                "document-1",
                "VPN 手册",
                MANAGER.id(),
                MANAGER.displayName(),
                MANAGER.departmentId(),
                DocumentVisibility.DEPARTMENT,
                "DRAFT",
                null,
                null,
                null,
                NOW.minusSeconds(60),
                NOW.minusSeconds(60),
                3);
    }

    private static KnowledgeRepository.DocumentVersion version(String content) {
        return new KnowledgeRepository.DocumentVersion(
                "version-1",
                "document-1",
                1,
                "vpn.txt",
                "text/plain",
                KnowledgeService.sha256(content),
                content,
                "DRAFT",
                MANAGER.id(),
                NOW.minusSeconds(60));
    }
}
