package com.exchange.admin.bff.users;

import com.exchange.admin.audit.AdminAction;
import com.exchange.admin.bff.audit.AdminAuditService;
import com.exchange.admin.bff.common.errors.AdminErrorCode;
import com.exchange.admin.bff.users.dto.UserViews;
import com.exchange.admin.bff.users.dto.UserViews.BalanceLine;
import com.exchange.admin.bff.users.dto.UserViews.Detail;
import com.exchange.admin.bff.users.dto.UserViews.KeyLine;
import com.exchange.admin.bff.users.dto.UserViews.SessionLine;
import com.exchange.admin.bff.users.dto.UserViews.Summary;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.apikey.ApiKeyRevocationService;
import com.exchange.user.apikey.ApiKeyRevokedReason;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.identity.UserStatus;
import com.exchange.user.identity.UserType;
import com.exchange.user.session.SessionRevokedReason;
import com.exchange.user.session.UserSessionRepository;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetService;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsersService {

    public record Outcome(User user, List<Long> subsAffected, int sessionsRevoked) {
    }

    private static final int MAX_PAGE = 100;

    private final UserRepository users;
    private final UserSessionRepository sessions;
    private final ApiKeyRevocationService apiKeys;
    private final BalanceService balances;
    private final AssetService assets;
    private final AdminAuditService audit;

    public UsersService(UserRepository users, UserSessionRepository sessions, ApiKeyRevocationService apiKeys,
                        BalanceService balances, AssetService assets, AdminAuditService audit) {
        this.users = users;
        this.sessions = sessions;
        this.apiKeys = apiKeys;
        this.balances = balances;
        this.assets = assets;
        this.audit = audit;
    }

    public UserViews.Page list(String q, UserStatus status, int page, int size) {
        String query = q == null || q.isBlank() ? null : q.trim();
        Long id = query != null && query.matches("\\d{1,18}") ? Long.parseLong(query) : -1L;
        Page<User> found = users.searchCustomers(query, id, status,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE)));
        return new UserViews.Page(found.map(Summary::of).getContent(), found.getTotalElements(),
                found.getNumber(), found.getSize());
    }

    public Detail detail(Long id) {
        User user = customer(id);
        Summary master = user.getParentUserId() == null ? null
                : users.findById(user.getParentUserId()).map(Summary::of).orElse(null);
        List<User> subs = users.findByParentUserId(id);

        List<Balance> rows = balances.list(id);
        Map<Long, Asset> byId = assets.listByIds(rows.stream().map(Balance::getAssetId).toList())
                .stream().collect(Collectors.toMap(Asset::getId, Function.identity()));

        List<Long> family = new ArrayList<>(subs.stream().map(User::getId).toList());
        family.add(id);

        return new Detail(Summary.of(user), master, subs.stream().map(Summary::of).toList(),
                rows.stream().map(b -> BalanceLine.of(b, byId.get(b.getAssetId()))).toList(),
                apiKeys.list(family).stream().map(KeyLine::of).toList(),
                sessions.findByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(id).stream().map(SessionLine::of).toList());
    }

    public User customer(Long id) {
        return users.findById(id)
                .filter(u -> u.getType() != UserType.SYSTEM)
                .orElseThrow(() -> new ApiException(AdminErrorCode.USER_NOT_FOUND));
    }

    @Transactional
    public Outcome freeze(Long by, Long userId, String reason, String ip) {
        User user = customer(userId);
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiException(AdminErrorCode.ALREADY_IN_THAT_STATE);
        }
        user.setStatus(UserStatus.SUSPENDED);
        user.setFrozenReason(reason);
        user.setFrozenWithMaster(false);
        users.save(user);
        int revoked = sessions.revokeAllForUser(userId, SessionRevokedReason.REVOKED_BY_ADMIN, Instant.now());

        List<Long> subs = new ArrayList<>();
        if (user.getType() == UserType.PRIMARY) {
            for (User sub : users.findByParentUserId(userId)) {
                if (sub.getStatus() == UserStatus.SUSPENDED) {
                    continue; // frozen on its own; leave it, and leave it marked as such
                }
                sub.setStatus(UserStatus.SUSPENDED);
                sub.setFrozenReason(reason);
                sub.setFrozenWithMaster(true);
                users.save(sub);
                subs.add(sub.getId());
            }
        }
        audit.record(by, AdminAction.USER_FROZEN, "user", userId.toString(), "{\"status\":\"ACTIVE\"}",
                "{\"status\":\"SUSPENDED\",\"reason\":" + json(reason) + ",\"subs\":" + subs
                        + ",\"sessionsRevoked\":" + revoked + "}", ip);
        return new Outcome(user, subs, revoked);
    }

    @Transactional
    public Outcome unfreeze(Long by, Long userId, String ip) {
        User user = customer(userId);
        if (user.getStatus() != UserStatus.SUSPENDED) {
            throw new ApiException(AdminErrorCode.ALREADY_IN_THAT_STATE);
        }
        user.setStatus(UserStatus.ACTIVE);
        user.setFrozenReason(null);
        user.setFrozenWithMaster(false);
        users.save(user);

        List<Long> subs = new ArrayList<>();
        if (user.getType() == UserType.PRIMARY) {
            for (User sub : users.findByParentUserId(userId)) {
                if (!sub.isFrozenWithMaster()) {
                    continue;
                }
                sub.setStatus(UserStatus.ACTIVE);
                sub.setFrozenReason(null);
                sub.setFrozenWithMaster(false);
                users.save(sub);
                subs.add(sub.getId());
            }
        }
        audit.record(by, AdminAction.USER_UNFROZEN, "user", userId.toString(), "{\"status\":\"SUSPENDED\"}",
                "{\"status\":\"ACTIVE\",\"subs\":" + subs + "}", ip);
        return new Outcome(user, subs, 0);
    }

    @Transactional
    public User suspendTrading(Long by, Long userId, String reason, String ip) {
        User user = customer(userId);
        if (user.isTradingSuspended()) {
            throw new ApiException(AdminErrorCode.ALREADY_IN_THAT_STATE);
        }
        user.setTradingSuspendedAt(Instant.now());
        user.setTradingSuspendedReason(reason);
        users.save(user);
        audit.record(by, AdminAction.USER_TRADING_SUSPENDED, "user", userId.toString(), "{\"trading\":true}",
                "{\"trading\":false,\"reason\":" + json(reason) + "}", ip);
        return user;
    }

    @Transactional
    public User resumeTrading(Long by, Long userId, String ip) {
        User user = customer(userId);
        if (!user.isTradingSuspended()) {
            throw new ApiException(AdminErrorCode.ALREADY_IN_THAT_STATE);
        }
        user.setTradingSuspendedAt(null);
        user.setTradingSuspendedReason(null);
        users.save(user);
        audit.record(by, AdminAction.USER_TRADING_RESUMED, "user", userId.toString(), "{\"trading\":false}",
                "{\"trading\":true}", ip);
        return user;
    }

    @Transactional
    public int revokeSessions(Long by, Long userId, String ip) {
        customer(userId);
        int revoked = sessions.revokeAllForUser(userId, SessionRevokedReason.REVOKED_BY_ADMIN, Instant.now());
        audit.record(by, AdminAction.USER_SESSIONS_REVOKED, "user", userId.toString(), null,
                "{\"sessionsRevoked\":" + revoked + "}", ip);
        return revoked;
    }

    @Transactional
    public void revokeApiKey(Long by, Long customerId, Long ownerId, UUID keyId, String ip) {
        customer(customerId);
        Long userId = ownerId == null ? customerId : ownerId;
        apiKeys.revoke(userId, keyId, ApiKeyRevokedReason.REVOKED_BY_ADMIN, ip);
        audit.record(by, AdminAction.USER_API_KEY_REVOKED, "api_key", keyId.toString(), null,
                "{\"userId\":" + userId + "}", ip);
    }

    private static String json(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
