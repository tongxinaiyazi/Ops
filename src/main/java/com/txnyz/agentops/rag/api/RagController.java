package com.txnyz.agentops.rag.api;

import com.txnyz.agentops.rag.application.RagService;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/rag")
public class RagController {

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    @GetMapping("/search")
    public SearchResponse search(@RequestParam @Size(min = 2, max = 1000) String query) {
        List<RagService.Evidence> evidence = ragService.search(query);
        return new SearchResponse(!evidence.isEmpty(), evidence);
    }

    public record SearchResponse(boolean sufficientEvidence, List<RagService.Evidence> evidence) {
    }
}
