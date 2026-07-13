package com.txnyz.agentops.shared.security;

/**
 * Supplies the identity already authenticated and revalidated by the server.
 */
public interface CurrentUserProvider {

    CurrentUser requireCurrentUser();
}
