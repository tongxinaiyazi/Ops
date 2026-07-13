package com.txnyz.agentops.knowledge.application;

import com.txnyz.agentops.audit.application.AuditService;
import com.txnyz.agentops.knowledge.domain.DocumentVisibility;
import com.txnyz.agentops.knowledge.domain.KnowledgeDocument;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KnowledgeService {

    private static final int CHUNK_SIZE = 900;
    private static final int CHUNK_OVERLAP = 120;

    private final KnowledgeRepository repository;
    private final CurrentUserProvider currentUserProvider;
    private final AuditService auditService;
    private final Clock clock;

    public KnowledgeService(
            KnowledgeRepository repository,
            CurrentUserProvider currentUserProvider,
            AuditService auditService,
            Clock clock) {
        this.repository = repository;
        this.currentUserProvider = currentUserProvider;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public KnowledgeDocument create(CreateCommand command) {
        CurrentUser user = requireManager();
        Instant now = clock.instant();
        String documentId = UUID.randomUUID().toString();
        String versionId = UUID.randomUUID().toString();
        KnowledgeDocument document = new KnowledgeDocument(
                documentId,
                command.title().strip(),
                user.id(),
                user.displayName(),
                command.visibility() == DocumentVisibility.DEPARTMENT ? user.departmentId() : null,
                command.visibility(),
                "DRAFT",
                null,
                null,
                null,
                now,
                now,
                0);
        KnowledgeRepository.DocumentVersion version = new KnowledgeRepository.DocumentVersion(
                versionId,
                documentId,
                1,
                command.originalFilename().strip(),
                "text/plain",
                sha256(command.content()),
                command.content().strip(),
                "DRAFT",
                user.id(),
                now);
        repository.insertDocument(document, version);
        auditService.recordSuccess(
                user, "KNOWLEDGE", "KNOWLEDGE_DOCUMENT_CREATED", "KNOWLEDGE_DOCUMENT",
                documentId, "知识文档已创建");
        return repository.findDocument(documentId).orElse(document);
    }

    @Transactional(readOnly = true)
    public PageResponse<KnowledgeDocument> list(int page, int size, String status, String keyword) {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        requireReader(user);
        boolean manageAll = user.hasRole("ADMIN");
        boolean manager = user.hasPermission("KNOWLEDGE_MANAGE");
        KnowledgeRepository.DocumentQuery query = new KnowledgeRepository.DocumentQuery(
                manageAll,
                manager,
                user.id(),
                user.departmentId(),
                status,
                keyword == null || keyword.isBlank() ? null : keyword.strip(),
                page * size,
                size);
        return PageResponse.of(repository.list(query), page, size, repository.count(query));
    }

    private static void requireReader(CurrentUser user) {
        if (user.hasRole("ADMIN") || user.hasPermission("KNOWLEDGE_READ")) {
            return;
        }
        throw ApiException.forbidden("KNOWLEDGE_READ_FORBIDDEN", "没有知识库读取权限");
    }

    @Transactional
    public String requestPublish(String documentId, long expectedVersion) {
        CurrentUser user = requireManager();
        KnowledgeDocument document = repository.findDocument(documentId)
                .orElseThrow(() -> ApiException.notFound("DOCUMENT_NOT_FOUND", "知识文档不存在"));
        if (!user.hasRole("ADMIN") && !document.ownerId().equals(user.id())) {
            throw ApiException.forbidden("DOCUMENT_PUBLISH_FORBIDDEN", "没有权限发布该文档");
        }
        if (document.activeVersionId() != null && "PUBLISHED".equals(document.status())) {
            throw ApiException.conflict("DOCUMENT_ALREADY_PUBLISHED", "当前版本已经发布");
        }
        KnowledgeRepository.DocumentVersion version = repository.findLatestVersion(documentId)
                .orElseThrow(() -> ApiException.conflict("DOCUMENT_VERSION_MISSING", "文档版本不可用"));
        Instant now = clock.instant();
        if (!repository.prepareIndex(documentId, version.id(), expectedVersion, now)) {
            throw ApiException.conflict("DOCUMENT_VERSION_CONFLICT", "文档已被其他人修改，请刷新后重试");
        }
        List<KnowledgeRepository.Chunk> chunks = chunk(document, version);
        repository.replaceChunks(documentId, version.id(), chunks);
        String jobId = UUID.randomUUID().toString();
        repository.insertIndexJob(new KnowledgeRepository.IndexJob(
                jobId, version.id(), "PENDING", 0, 5, null, null));
        auditService.recordSuccess(
                user, "KNOWLEDGE", "KNOWLEDGE_INDEX_REQUESTED", "KNOWLEDGE_DOCUMENT",
                documentId, "知识文档已提交索引与发布");
        return jobId;
    }

    private CurrentUser requireManager() {
        CurrentUser user = currentUserProvider.requireCurrentUser();
        if (!user.hasRole("ADMIN") && !user.hasPermission("KNOWLEDGE_MANAGE")) {
            throw ApiException.forbidden("KNOWLEDGE_MANAGE_FORBIDDEN", "没有知识库管理权限");
        }
        return user;
    }

    private static List<KnowledgeRepository.Chunk> chunk(
            KnowledgeDocument document, KnowledgeRepository.DocumentVersion version) {
        String content = version.contentText().replace("\r\n", "\n").strip();
        if (content.isBlank()) {
            throw ApiException.badRequest("DOCUMENT_EMPTY", "文档内容不能为空");
        }
        List<KnowledgeRepository.Chunk> result = new ArrayList<>();
        int start = 0;
        int number = 0;
        while (start < content.length()) {
            int end = Math.min(content.length(), start + CHUNK_SIZE);
            if (end < content.length()) {
                int boundary = content.lastIndexOf('\n', end);
                if (boundary > start + CHUNK_SIZE / 2) {
                    end = boundary;
                }
            }
            String text = content.substring(start, end).strip();
            if (!text.isEmpty()) {
                String id = deterministicChunkId(version.id() + ':' + number + ':' + text);
                result.add(new KnowledgeRepository.Chunk(
                        id,
                        document.id(),
                        version.id(),
                        number,
                        text,
                        sha256(text),
                        null,
                        "chunk-" + (number + 1),
                        Math.max(1, text.length() / 2),
                        "PENDING",
                        document.title(),
                        version.versionNo(),
                        document.visibility(),
                        document.departmentId(),
                        document.ownerId()));
                number++;
            }
            if (end >= content.length()) {
                break;
            }
            start = Math.max(start + 1, end - CHUNK_OVERLAP);
        }
        return result;
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String deterministicChunkId(String value) {
        String hex = sha256(value);
        return hex.substring(0, 8) + '-' + hex.substring(8, 12) + '-' + hex.substring(12, 16)
                + '-' + hex.substring(16, 20) + '-' + hex.substring(20, 32);
    }

    public record CreateCommand(
            String title, String originalFilename, String content, DocumentVisibility visibility) {
    }
}
