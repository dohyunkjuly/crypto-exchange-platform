package com.exchange.user.apikey;

import com.exchange.common.crypto.AesGcmCipher;
import com.exchange.user.apikey.dto.CreatedApiKey;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.user.mfa.MfaService;
import com.exchange.user.apikey.exception.ApiKeyExceptions.ApiKeyNotFoundException;
import com.exchange.user.apikey.exception.ApiKeyExceptions.WithdrawalRequiresAllowlistException;
import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApiKeyService {

    private static final String KEY_ID = "v1";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EligibilityService eligibility;
    private final MfaService mfa;
    private final UserApiKeyRepository apiKeys;
    private final UserAuthEventRepository authEvents;
    private final AesGcmCipher cipher;

    public ApiKeyService(EligibilityService eligibility, MfaService mfa,
                         UserApiKeyRepository apiKeys, UserAuthEventRepository authEvents,
                         @Value("${API_KEY_ENCRYPTION_KEY}") String base64EncryptionKey) {
        this.eligibility = eligibility;
        this.mfa = mfa;
        this.apiKeys = apiKeys;
        this.authEvents = authEvents;
        this.cipher = new AesGcmCipher(Base64.getDecoder().decode(base64EncryptionKey));
    }

    @Transactional
    public CreatedApiKey create(Long userId, String label, boolean canRead, boolean canTrade,
                                boolean canWithdraw, List<String> ipAllowlist, Instant expiresAt,
                                String mfaCode, String ipAddress) {
        return create(userId, userId, label, canRead, canTrade, canWithdraw, ipAllowlist, expiresAt, mfaCode,
                ipAddress);
    }

    @Transactional
    public CreatedApiKey createForSubAccount(Long masterId, Long subId, String label, boolean canRead,
                                             boolean canTrade, List<String> ipAllowlist, Instant expiresAt,
                                             String mfaCode, String ipAddress) {
        return create(masterId, subId, label, canRead, canTrade, false, ipAllowlist, expiresAt, mfaCode,
                ipAddress);
    }

    private CreatedApiKey create(Long gatedId, Long userId, String label, boolean canRead, boolean canTrade,
                                 boolean canWithdraw, List<String> ipAllowlist, Instant expiresAt,
                                 String mfaCode, String ipAddress) {
        eligibility.requireCanCreateApiKey(gatedId);
        if (canTrade) {
            eligibility.requireTradingNotSuspended(userId);
        }
        mfa.challenge(gatedId, mfaCode, ipAddress);
        if (canWithdraw && (ipAllowlist == null || ipAllowlist.isEmpty())) {
            throw new WithdrawalRequiresAllowlistException();
        }

        String publicId = "ak_" + randomToken(18);
        String secret = randomToken(32);
        byte[] encryptedSecret = cipher.encrypt(secret.getBytes(StandardCharsets.UTF_8));

        UserApiKey key = UserApiKey.hmac(userId, label, publicId, encryptedSecret, KEY_ID);
        key.setCanRead(canRead);
        key.setCanTrade(canTrade);
        key.setCanWithdraw(canWithdraw);
        key.setIpAllowlist(toJsonArray(ipAllowlist));
        key.setExpiresAt(expiresAt);
        key = apiKeys.save(key);

        authEvents.save(UserAuthEvent.builder()
                .userId(userId)
                .eventType(AuthEventType.API_KEY_CREATED)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .build());

        return new CreatedApiKey(key, secret);
    }

    public List<UserApiKey> list(Long userId) {
        return apiKeys.findByUserIdOrderByCreatedAtDesc(userId);
    }

    public List<UserApiKey> list(Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : apiKeys.findByUserIdInOrderByCreatedAtDesc(userIds);
    }

    /** Only for recomputing a signature, the reason it is encrypted not hashed. Never log or return it. */
    public String decryptSecret(UserApiKey key) {
        if (key.getKeyType() != ApiKeyType.HMAC_SHA256 || key.getSecretEncrypted() == null) {
            throw new IllegalArgumentException("key " + key.getId() + " has no HMAC secret");
        }
        return new String(cipher.decrypt(key.getSecretEncrypted()), StandardCharsets.UTF_8);
    }

    @Transactional
    public void touchLastUsed(UUID keyId, Instant at) {
        apiKeys.touchLastUsed(keyId, at);
    }

    /** Same step-up as creating: widening permissions is minting a new credential in all but name. */
    @Transactional
    public UserApiKey update(Long userId, UUID keyId, String label, boolean canRead, boolean canTrade,
                             boolean canWithdraw, List<String> ipAllowlist, Instant expiresAt, String mfaCode,
                             String ipAddress) {
        UserApiKey key = apiKeys.findById(keyId)
                .filter(k -> k.getUserId().equals(userId) && k.getRevokedAt() == null)
                .orElseThrow(ApiKeyNotFoundException::new);
        if (canTrade && !key.isCanTrade()) {
            eligibility.requireTradingNotSuspended(userId);
        }
        mfa.challenge(userId, mfaCode, ipAddress);
        if (canWithdraw && (ipAllowlist == null || ipAllowlist.isEmpty())) {
            throw new WithdrawalRequiresAllowlistException();
        }
        key.setLabel(label);
        key.setCanRead(canRead);
        key.setCanTrade(canTrade);
        key.setCanWithdraw(canWithdraw);
        key.setIpAllowlist(toJsonArray(ipAllowlist));
        key.setExpiresAt(expiresAt);
        authEvents.save(UserAuthEvent.builder()
                .userId(userId)
                .eventType(AuthEventType.API_KEY_UPDATED)
                .outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress)
                .build());
        return apiKeys.save(key);
    }

    @Transactional
    public void revoke(Long userId, UUID keyId, ApiKeyRevokedReason reason, String ipAddress) {
        new ApiKeyRevocationService(apiKeys, authEvents).revoke(userId, keyId, reason, ipAddress);
    }

    private static String randomToken(int bytes) {
        byte[] raw = new byte[bytes];
        RANDOM.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static String toJsonArray(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"')
                    .append(values.get(i).replace("\\", "\\\\").replace("\"", "\\\""))
                    .append('"');
        }
        return json.append(']').toString();
    }
}
