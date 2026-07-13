package com.txnyz.agentops.identity.infrastructure.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
final class SecurityProblemWriter {

    private final ObjectMapper objectMapper;

    SecurityProblemWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    void write(HttpServletResponse response, int status, String title, String code, String detail)
            throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsetsHolder.UTF_8);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "https://agentops.local/problems/" + code.toLowerCase());
        body.put("title", title);
        body.put("status", status);
        body.put("detail", detail);
        body.put("code", code);
        body.put("traceId", MDC.get("traceId"));
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    private static final class StandardCharsetsHolder {
        private static final String UTF_8 = "UTF-8";

        private StandardCharsetsHolder() {
        }
    }
}
