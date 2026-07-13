package com.txnyz.agentops.identity.infrastructure.cache;

import com.txnyz.agentops.identity.application.LoginRateLimiter;
import com.txnyz.agentops.shared.api.ApiException;
import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
final class RedisLoginRateLimiter implements LoginRateLimiter {

    private static final int MAX_ATTEMPTS = 10;
    private static final Duration WINDOW = Duration.ofMinutes(5);

    private final StringRedisTemplate redis;

    RedisLoginRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void check(String subjectHash, String ipHash) {
        String key = key(subjectHash, ipHash);
        try {
            Long attempts = redis.opsForValue().increment(key);
            if (attempts != null && attempts == 1) {
                redis.expire(key, WINDOW);
            }
            if (attempts != null && attempts > MAX_ATTEMPTS) {
                throw ApiException.tooManyRequests("LOGIN_RATE_LIMITED", "登录尝试过多，请稍后重试");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (DataAccessException exception) {
            throw ApiException.serviceUnavailable("RATE_LIMIT_UNAVAILABLE", "登录保护服务暂时不可用");
        }
    }

    @Override
    public void clear(String subjectHash, String ipHash) {
        try {
            redis.delete(key(subjectHash, ipHash));
        } catch (DataAccessException exception) {
            throw ApiException.serviceUnavailable("RATE_LIMIT_UNAVAILABLE", "登录保护服务暂时不可用");
        }
    }

    private static String key(String subjectHash, String ipHash) {
        return "agentops:rate:v1:login:" + subjectHash + ':' + ipHash;
    }
}
