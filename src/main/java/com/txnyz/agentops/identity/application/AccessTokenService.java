package com.txnyz.agentops.identity.application;

import com.txnyz.agentops.shared.security.CurrentUser;
import java.time.Instant;

public interface AccessTokenService {

    IssuedAccessToken issue(CurrentUser user);

    AccessTokenClaims decode(String token);

    record IssuedAccessToken(String value, Instant expiresAt) {
    }

    record AccessTokenClaims(String subject, int tokenVersion) {
    }
}
