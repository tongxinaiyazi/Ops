package com.txnyz.agentops.identity.application;

public interface LoginRateLimiter {

    void check(String subjectHash, String ipHash);

    void clear(String subjectHash, String ipHash);
}
