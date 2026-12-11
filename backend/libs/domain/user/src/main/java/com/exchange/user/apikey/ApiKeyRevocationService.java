package com.exchange.user.apikey;

import com.exchange.user.apikey.exception.ApiKeyExceptions.ApiKeyNotFoundException;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApiKeyRevocationService {

    private final UserApiKeyRepository apiKeys;
    private final UserAuthEventRepository authEvents;

    public ApiKeyRevocationService(UserApiKeyRepository apiKeys, UserAuthEventRepository authEvents) {
        this.apiKeys = apiKeys;
        this.authEvents = authEvents;
    }

    public List<UserApiKey> list(Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : apiKeys.findByUserIdInOrderByCreatedAtDesc(userIds);
    }

    @Transactional
    public void revoke(Long userId, UUID keyId, ApiKeyRevokedReason reason, String ipAddress) {
        UserApiKey key = apiKeys.findById(keyId)
                .filter(k -> k.getUserId().equals(userId))
                .orElseThrow(ApiKeyNotFoundException::new);
        key.revoke(reason, Instant.now());

        authEvents.save(UserAuthEvent.builder()
                .userId(userId)
                .eventType(AuthEventType.API_KEY_REVOKED)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .build());
    }
}
