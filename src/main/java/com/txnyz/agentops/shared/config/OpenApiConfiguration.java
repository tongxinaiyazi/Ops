package com.txnyz.agentops.shared.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "智维云 AgentOps API",
                version = "v1",
                description = "企业 IT 服务台、权限感知 RAG 与受控 Agent API",
                contact = @Contact(name = "AgentOps Engineering")),
        servers = @Server(url = "/", description = "当前部署"),
        security = @SecurityRequirement(name = "bearerAuth"))
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT",
        description = "登录返回的短期 Access Token；Refresh Token 仅存在 HttpOnly Cookie 中")
class OpenApiConfiguration {
}
