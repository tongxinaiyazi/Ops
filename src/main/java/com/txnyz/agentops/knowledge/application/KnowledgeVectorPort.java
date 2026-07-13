package com.txnyz.agentops.knowledge.application;

import com.txnyz.agentops.shared.security.CurrentUser;
import java.util.List;

public interface KnowledgeVectorPort {

    void replaceVersion(List<KnowledgeRepository.Chunk> chunks);

    List<VectorHit> search(String query, CurrentUser user, int topK, double threshold);

    record VectorHit(String chunkId, double score) {
    }
}
