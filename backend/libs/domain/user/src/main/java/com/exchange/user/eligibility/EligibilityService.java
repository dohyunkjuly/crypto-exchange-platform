package com.exchange.user.eligibility;

import com.exchange.user.eligibility.exception.EligibilityExceptions.EmailNotVerifiedException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.KycRequiredException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.MfaRequiredException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.TradingSuspendedException;
import com.exchange.user.eligibility.exception.EligibilityExceptions.AccountFrozenException;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserStatus;
import com.exchange.user.identity.UserType;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.kyc.KycLevel;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EligibilityService {

    public static final KycLevel TRADING_LEVEL = KycLevel.BASIC;

    public static final KycLevel API_KEY_LEVEL = KycLevel.INTERMEDIATE;

    private final UserRepository users;

    public EligibilityService(UserRepository users) {
        this.users = users;
    }

    public void requireCanTrade(User user) {
        User gated = gated(user);
        // Both rows must be ACTIVE, or a frozen master's sub keeps trading.
        if (user.getStatus() != UserStatus.ACTIVE || gated.getStatus() != UserStatus.ACTIVE
                || user.getType() == UserType.SYSTEM) {
            throw new AccountFrozenException();
        }
        requireNotSuspended(user, gated);
        require(gated, TRADING_LEVEL);
    }

    public void requireTradingNotSuspended(User user) {
        requireNotSuspended(user, gated(user));
    }

    @Transactional(readOnly = true)
    public void requireTradingNotSuspended(Long userId) {
        requireTradingNotSuspended(users.findById(userId).orElseThrow(
                () -> new IllegalArgumentException("no such user: " + userId)));
    }

    private static void requireNotSuspended(User user, User gated) {
        if (user.isTradingSuspended() || gated.isTradingSuspended()) {
            throw new TradingSuspendedException();
        }
    }

    public boolean canTrade(User user) {
        return canTrade(user, gated(user));
    }

    public Set<Long> whoCanTrade(Collection<Long> userIds) {
        List<User> asked = users.findAllById(userIds);
        Map<Long, User> masters = users.findAllById(asked.stream().filter(EligibilityService::hasMaster)
                        .map(User::getParentUserId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return asked.stream()
                .filter(user -> canTrade(user, hasMaster(user) ? masters.getOrDefault(user.getParentUserId(), user) : user))
                .map(User::getId).collect(Collectors.toSet());
    }

    private boolean canTrade(User user, User gated) {
        return user.getStatus() == UserStatus.ACTIVE && gated.getStatus() == UserStatus.ACTIVE
                && user.getType() != UserType.SYSTEM
                && !user.isTradingSuspended() && !gated.isTradingSuspended()
                && gated.isEmailVerified() && holdsLevel(gated, TRADING_LEVEL) && gated.isMfaEnabled();
    }

    private User gated(User user) {
        return hasMaster(user) ? users.findById(user.getParentUserId()).orElse(user) : user;
    }

    private static boolean hasMaster(User user) {
        return user.getType() == UserType.SUB && user.getParentUserId() != null;
    }

    @Transactional(readOnly = true)
    public void requireCanCreateApiKey(Long userId) {
        User user = users.findById(userId).orElseThrow(
                () -> new IllegalArgumentException("no such user: " + userId));
        require(user, API_KEY_LEVEL);
    }

    private void require(User user, KycLevel required) {
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException();
        }
        if (!holdsLevel(user, required)) {
            throw new KycRequiredException(required);
        }
        if (!user.isMfaEnabled()) {
            throw new MfaRequiredException();
        }
    }

    /** Level and expiry: verification lapses at an instant with no write, so the level alone goes stale. */
    private boolean holdsLevel(User user, KycLevel required) {
        if (!user.getKycLevel().atLeast(required)) {
            return false;
        }
        Instant until = user.getKycVerifiedUntil();
        return until == null || until.isAfter(Instant.now());
    }
}
