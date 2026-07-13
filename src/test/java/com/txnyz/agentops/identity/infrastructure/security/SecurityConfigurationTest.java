package com.txnyz.agentops.identity.infrastructure.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.txnyz.agentops.identity.application.AuthService;
import com.txnyz.agentops.shared.api.GlobalExceptionHandler;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = SecurityConfigurationTest.SecurityProbeController.class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Import({
    SecurityConfiguration.class,
    SecurityProblemWriter.class,
    MetricsAuthenticationFilter.class,
    JwtAuthenticationFilter.class,
    GlobalExceptionHandler.class,
    SecurityConfigurationTest.SecurityProbeController.class,
    SecurityConfigurationTest.PropertiesConfiguration.class
})
class SecurityConfigurationTest {

    private static final String METRICS_TOKEN = "test-only-metrics-token-that-is-long-enough-0001";

    private final MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    SecurityConfigurationTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void protectedApiReturnsProblemDetailsWhenAuthenticationIsMissing() throws Exception {
        mockMvc.perform(get("/api/v1/security-test/manage"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void protectedApiReturnsForbiddenWhenPermissionIsMissing() throws Exception {
        mockMvc.perform(get("/api/v1/security-test/manage")
                        .with(user("employee").authorities(new SimpleGrantedAuthority("TICKET_READ_OWN"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void protectedApiAllowsTheRequiredPermission() throws Exception {
        mockMvc.perform(get("/api/v1/security-test/manage")
                        .with(user("engineer").authorities(new SimpleGrantedAuthority("TICKET_MANAGE"))))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    void malformedBearerTokenIsRejectedBeforeTheController() throws Exception {
        mockMvc.perform(get("/api/v1/security-test/manage").header("Authorization", "Token invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"));
    }

    @Test
    void prometheusEndpointRejectsRequestsWithoutTheDedicatedToken() throws Exception {
        mockMvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer ordinary-user-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void prometheusEndpointAcceptsTheDedicatedToken() throws Exception {
        mockMvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer " + METRICS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().string("metrics"));
    }

    @RestController
    public static class SecurityProbeController {

        @GetMapping("/api/v1/security-test/manage")
        @PreAuthorize("hasAuthority('TICKET_MANAGE')")
        public String manage() {
            return "ok";
        }

        @GetMapping("/actuator/prometheus")
        public String metrics() {
            return "metrics";
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class PropertiesConfiguration {

        @Bean
        AgentOpsProperties agentOpsProperties() {
            return new AgentOpsProperties(
                    new AgentOpsProperties.Security(
                            "agentops-test",
                            "test-only-jwt-secret-that-is-long-enough-for-hmac-signing-0001",
                            METRICS_TOKEN,
                            Duration.ofMinutes(15),
                            Duration.ofDays(7),
                            "http://localhost:5173",
                            false),
                    new AgentOpsProperties.Agent(false, 6, Duration.ofSeconds(120), Duration.ofMinutes(15)),
                    new AgentOpsProperties.Rag(
                            false, 6, 0.62, "fake-embedding", 384, "test-collection", Duration.ofSeconds(5)));
        }
    }
}
