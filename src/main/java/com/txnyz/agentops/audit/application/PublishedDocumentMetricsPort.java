package com.txnyz.agentops.audit.application;

import com.txnyz.agentops.shared.security.CurrentUser;

/** Supplies permission-aware knowledge metrics without exposing a knowledge Mapper. */
public interface PublishedDocumentMetricsPort {

    long countVisiblePublishedDocuments(CurrentUser user);
}
