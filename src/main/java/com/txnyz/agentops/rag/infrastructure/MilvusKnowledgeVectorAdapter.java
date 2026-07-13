package com.txnyz.agentops.rag.infrastructure;

import com.txnyz.agentops.knowledge.application.KnowledgeRepository;
import com.txnyz.agentops.knowledge.application.KnowledgeVectorPort;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
final class MilvusKnowledgeVectorAdapter implements KnowledgeVectorPort {

    private final ObjectProvider<VectorStore> vectorStores;
    private final AgentOpsProperties properties;

    MilvusKnowledgeVectorAdapter(ObjectProvider<VectorStore> vectorStores, AgentOpsProperties properties) {
        this.vectorStores = vectorStores;
        this.properties = properties;
    }

    @Override
    public void replaceVersion(List<KnowledgeRepository.Chunk> chunks) {
        if (chunks.isEmpty()) {
            return;
        }
        VectorStore vectorStore = requireVectorStore();
        vectorStore.delete(chunks.stream().map(KnowledgeRepository.Chunk::id).toList());
        List<Document> documents = new ArrayList<>(chunks.size());
        for (KnowledgeRepository.Chunk chunk : chunks) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("chunk_id", chunk.id());
            metadata.put("document_id", chunk.documentId());
            metadata.put("version_id", chunk.versionId());
            metadata.put("chunk_no", chunk.chunkNo());
            metadata.put("document_title", chunk.documentTitle());
            metadata.put("version_no", chunk.versionNo());
            metadata.put("visibility", chunk.visibility().name());
            metadata.put("owner_id", chunk.ownerId());
            if (chunk.departmentId() != null) {
                metadata.put("department_id", chunk.departmentId());
            }
            documents.add(new Document(chunk.id(), "passage: " + chunk.content(), metadata));
        }
        vectorStore.add(documents);
    }

    @Override
    public List<VectorHit> search(String query, CurrentUser user, int topK, double threshold) {
        SearchRequest.Builder request = SearchRequest.builder()
                .query("query: " + query)
                .topK(topK)
                .similarityThreshold(threshold);
        if (!user.hasRole("ADMIN")) {
            String filter = "visibility == 'ORGANIZATION' || owner_id == '" + user.id()
                    + "' || (visibility == 'DEPARTMENT' && department_id == '"
                    + user.departmentId() + "')";
            request.filterExpression(filter);
        }
        return requireVectorStore().similaritySearch(request.build()).stream()
                .map(document -> new VectorHit(
                        String.valueOf(document.getMetadata().get("chunk_id")),
                        document.getScore() == null ? 0 : document.getScore()))
                .toList();
    }

    private VectorStore requireVectorStore() {
        if (!properties.rag().enabled()) {
            throw ApiException.serviceUnavailable("RAG_DISABLED", "RAG 尚未启用");
        }
        VectorStore vectorStore = vectorStores.getIfAvailable();
        if (vectorStore == null) {
            throw ApiException.serviceUnavailable("VECTOR_STORE_UNAVAILABLE", "向量检索服务暂时不可用");
        }
        return vectorStore;
    }
}
