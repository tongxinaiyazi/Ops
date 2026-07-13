package com.txnyz.agentops.identity.infrastructure.security;

import com.txnyz.agentops.identity.application.AccessTokenService;
import com.txnyz.agentops.shared.api.ApiException;
import com.txnyz.agentops.shared.config.AgentOpsProperties;
import com.txnyz.agentops.shared.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

@Component
final class JwtAccessTokenService implements AccessTokenService {

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final AgentOpsProperties properties;
    private final Clock clock;

    JwtAccessTokenService(AgentOpsProperties properties, Clock clock) {
        byte[] secretBytes = properties.security().jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 bytes");
        }
        SecretKey key = new SecretKeySpec(secretBytes, "HmacSHA256");
        this.encoder = NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build();
        NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        jwtDecoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.security().issuer()));
        this.decoder = jwtDecoder;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public IssuedAccessToken issue(CurrentUser user) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(properties.security().accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.security().issuer())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(user.id())
                .claim("username", user.username())
                .claim("department_id", user.departmentId())
                .claim("roles", List.copyOf(user.roles()))
                .claim("permissions", List.copyOf(user.permissions()))
                .claim("token_version", user.tokenVersion())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedAccessToken(value, expiresAt);
    }

    @Override
    public AccessTokenClaims decode(String token) {
        try {
            Jwt jwt = decoder.decode(token);
            Number tokenVersion = jwt.getClaim("token_version");
            if (tokenVersion == null) {
                throw ApiException.unauthorized("ACCESS_TOKEN_INVALID", "访问令牌无效");
            }
            return new AccessTokenClaims(jwt.getSubject(), tokenVersion.intValue());
        } catch (JwtException exception) {
            throw ApiException.unauthorized("ACCESS_TOKEN_INVALID", "访问令牌无效或已过期");
        }
    }
}
