package com.txnyz.agentops.shared.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "agentops")
public record AgentOpsProperties(
        @Valid @NotNull Security security,
        @Valid @NotNull Agent agent,
        @Valid @NotNull Rag rag) {

    public record Security(
            @NotBlank String issuer,
            @NotBlank String jwtSecret,
            @NotNull @Pattern(regexp = "^$|.{32,}$") String metricsToken,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl,
            @NotBlank String allowedOrigin,
            boolean secureCookie) {
    }

    public record Agent(
            boolean enabled,
            @Min(1) @Max(6) int maxToolIterations,
            @NotNull Duration timeout,
            @NotNull Duration proposalTtl) {
    }

    public record Rag(
            boolean enabled,
            @Min(1) @Max(50) int topK,
            @Min(0) @Max(1) double similarityThreshold,
            @NotBlank String embeddingModel,
            @Min(1) int embeddingDimensions,
            @NotBlank String collectionName,
            @NotNull Duration indexPollInterval) {
    }
}
