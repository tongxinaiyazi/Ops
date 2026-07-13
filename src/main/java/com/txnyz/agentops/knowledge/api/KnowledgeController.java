package com.txnyz.agentops.knowledge.api;

import com.txnyz.agentops.knowledge.application.KnowledgeService;
import com.txnyz.agentops.knowledge.domain.DocumentVisibility;
import com.txnyz.agentops.knowledge.domain.KnowledgeDocument;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.api.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/knowledge/documents")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @PostMapping
    public ResponseEntity<DocumentResponse> create(@Valid @RequestBody CreateDocumentRequest request) {
        KnowledgeDocument created = knowledgeService.create(new KnowledgeService.CreateCommand(
                request.title(), request.originalFilename(), request.content(), request.visibility()));
        return ResponseEntity.status(201).body(DocumentResponse.from(created));
    }

    @GetMapping
    public PageResponse<DocumentResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("PAGE_INVALID", "分页参数无效");
        }
        PageResponse<KnowledgeDocument> result = knowledgeService.list(page, size, status, keyword);
        return PageResponse.of(
                result.items().stream().map(DocumentResponse::from).toList(),
                result.page(), result.size(), result.total());
    }

    @PostMapping("/{id}/publish")
    public ResponseEntity<PublishResponse> publish(
            @PathVariable String id, @Valid @RequestBody PublishRequest request) {
        String jobId = knowledgeService.requestPublish(id, request.version());
        return ResponseEntity.accepted().body(new PublishResponse(jobId, "PENDING"));
    }

    public record CreateDocumentRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 255) String originalFilename,
            @NotBlank @Size(max = 200000) String content,
            @NotNull DocumentVisibility visibility) {
    }

    public record PublishRequest(long version) {
    }

    public record PublishResponse(String jobId, String status) {
    }

    public record DocumentResponse(
            String id,
            String title,
            String categoryName,
            String status,
            Integer activeVersion,
            String visibility,
            String ownerName,
            Instant updatedAt,
            Instant indexedAt,
            long version) {
        static DocumentResponse from(KnowledgeDocument document) {
            String status = "REVIEW".equals(document.status()) ? "REVIEWING" : document.status();
            String visibility = "ORGANIZATION".equals(document.visibility().name())
                    ? "PUBLIC"
                    : document.visibility().name();
            return new DocumentResponse(
                    document.id(), document.title(), "企业知识", status, document.activeVersion(),
                    visibility, document.ownerName(), document.updatedAt(), document.indexedAt(),
                    document.version());
        }
    }
}
