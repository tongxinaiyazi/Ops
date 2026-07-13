package com.txnyz.agentops.shared.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

public final class CurrentUserAuthenticationToken extends AbstractAuthenticationToken {

    private final CurrentUser currentUser;

    public CurrentUserAuthenticationToken(
            CurrentUser currentUser, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.currentUser = currentUser;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public CurrentUser getPrincipal() {
        return currentUser;
    }
}
