package com.txnyz.agentops.rag.application;

import com.txnyz.agentops.knowledge.application.KnowledgeRepository;
import com.txnyz.agentops.knowledge.application.KnowledgeVectorPort;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import com.txnyz.agentops.shared.security.CurrentUserProvider;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RagService {

    private final KnowledgeVectorPort vectorPort;
    private final KnowledgeRepository knowledgeRepository;
    private final CurrentUserProvider currentUserProvider;
    private final AgentOpsProperties properties;

    public RagService(
            KnowledgeVectorPort vectorPort,
            KnowledgeRepository knowledgeRepository,
            CurrentUserProvider currentUserProvider,
            AgentOpsProperties properties) {
        this.vectorPort = vectorPort;
        this.knowledgeRepository = knowledgeRepository;
        this.currentUserProvider = currentUserProvider;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public List<Evidence> search(String query) {
        return search(query, currentUserProvider.requireCurrentUser());
    }

    @Transactional(readOnly = true)
    public List<Evidence> search(String query, CurrentUser user) {
        if (!user.hasRole("ADMIN") && !user.hasPermission("KNOWLEDGE_READ")) {
            throw ApiException.forbidden("KNOWLEDGE_READ_FORBIDDEN", "没有知识库读取权限");
        }
        if (query == null || query.isBlank()) {
            throw ApiException.badRequest("RAG_QUERY_EMPTY", "检索问题不能为空");
        }
        List<KnowledgeVectorPort.VectorHit> hits = vectorPort.search(
                query.strip(), user, properties.rag().topK(), properties.rag().similarityThreshold());
        List<String> ids = hits.stream().map(KnowledgeVectorPort.VectorHit::chunkId).toList();
        Map<String, KnowledgeRepository.Chunk> authorized = new LinkedHashMap<>();
        knowledgeRepository.findAuthorizedChunks(ids, user).forEach(chunk -> authorized.put(chunk.id(), chunk));
        return hits.stream()
                .filter(hit -> authorized.containsKey(hit.chunkId()))
                .map(hit -> Evidence.from(authorized.get(hit.chunkId()), hit.score()))
                .toList();
    }

    public record Evidence(
            String chunkId,
            String documentId,
            String documentTitle,
            int version,
            String location,
            String content,
            double score) {
        static Evidence from(KnowledgeRepository.Chunk chunk, double score) {
            return new Evidence(
                    chunk.id(), chunk.documentId(), chunk.documentTitle(), chunk.versionNo(),
                    chunk.sectionPath(), chunk.content(), score);
        }
    }
}
