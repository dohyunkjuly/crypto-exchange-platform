package com.exchange.user.subaccount;

import com.exchange.user.audit.AuthEventType;
import com.exchange.user.audit.AuthOutcome;
import com.exchange.user.audit.UserAuthEvent;
import com.exchange.user.audit.UserAuthEventRepository;
import com.exchange.user.eligibility.exception.EligibilityExceptions.TradingSuspendedException;
import com.exchange.user.identity.SubPurpose;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.identity.UserStatus;
import com.exchange.user.identity.UserType;
import com.exchange.user.subaccount.exception.SubAccountExceptions.NotAMasterAccountException;
import com.exchange.user.subaccount.exception.SubAccountExceptions.SubAccountFrozenException;
import com.exchange.user.subaccount.exception.SubAccountExceptions.SubAccountLimitReachedException;
import com.exchange.user.subaccount.exception.SubAccountExceptions.SubAccountNotFoundException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lead and copy accounts are subs that {@link #list} and {@link #get} never return, so no manual act reaches one. */
@Service
public class SubAccountService {

    public static final int MAX_SUB_ACCOUNTS = 20;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final UserAuthEventRepository authEvents;

    public SubAccountService(UserRepository users, UserAuthEventRepository authEvents) {
        this.users = users;
        this.authEvents = authEvents;
    }

    @Transactional
    public User create(Long masterId, String label, String ipAddress) {
        master(masterId);
        if (list(masterId).size() >= MAX_SUB_ACCOUNTS) {
            throw new SubAccountLimitReachedException("a master account may have " + MAX_SUB_ACCOUNTS + " sub-accounts");
        }
        return save(masterId, SubPurpose.STANDARD, label, ipAddress);
    }

    @Transactional
    public User createForCopyTrading(Long masterId, SubPurpose purpose, String label, String ipAddress) {
        if (purpose == SubPurpose.STANDARD) {
            throw new IllegalArgumentException("an ordinary sub-account is made by create");
        }
        master(masterId);
        return save(masterId, purpose, label, ipAddress);
    }

    private User save(Long masterId, SubPurpose purpose, String label, String ipAddress) {
        User sub = new User(virtualEmail(), null);
        sub.setName(label);
        sub.setType(UserType.SUB);
        sub.setSubPurpose(purpose);
        sub.setParentUserId(masterId);
        sub.setTradeGroupId(masterId);
        sub.setEmailVerified(true);
        sub = users.save(sub);
        record(masterId, AuthEventType.SUB_ACCOUNT_CREATED, sub.getId(), ipAddress);
        return sub;
    }

    @Transactional(readOnly = true)
    public List<User> list(Long masterId) {
        master(masterId);
        return users.findByParentUserId(masterId).stream()
                .filter(sub -> sub.getSubPurpose() == SubPurpose.STANDARD).toList();
    }

    @Transactional(readOnly = true)
    public User get(Long masterId, Long subId) {
        return users.findById(subId)
                .filter(u -> u.getType() == UserType.SUB && masterId.equals(u.getParentUserId())
                        && u.getSubPurpose() == SubPurpose.STANDARD)
                .orElseThrow(() -> new SubAccountNotFoundException("no sub-account " + subId));
    }

    @Transactional
    public User setFrozen(Long masterId, Long subId, boolean frozen, String ipAddress) {
        User sub = get(masterId, subId);
        sub.setStatus(frozen ? UserStatus.SUSPENDED : UserStatus.ACTIVE);
        record(masterId, frozen ? AuthEventType.SUB_ACCOUNT_FROZEN : AuthEventType.SUB_ACCOUNT_UNFROZEN, subId,
                ipAddress);
        return users.save(sub);
    }

    /** Refuses a frozen or suspended side, or a suspended sub's funds would move to a sibling that trades. */
    @Transactional(readOnly = true)
    public void requireTransferable(Long masterId, Long fromUserId, Long toUserId) {
        if (master(masterId).isTradingSuspended()) {
            throw new TradingSuspendedException();
        }
        for (Long side : List.of(fromUserId, toUserId)) {
            if (side.equals(masterId)) {
                continue;
            }
            User sub = get(masterId, side);
            if (sub.getStatus() != UserStatus.ACTIVE) {
                throw new SubAccountFrozenException("sub-account " + side + " is frozen");
            }
            if (sub.isTradingSuspended()) {
                throw new TradingSuspendedException();
            }
        }
    }

    @Transactional(readOnly = true)
    public List<Long> familyIds(Long masterId) {
        List<Long> ids = new ArrayList<>(List.of(masterId));
        users.findByParentUserId(masterId).forEach(sub -> ids.add(sub.getId()));
        return ids;
    }

    /** Random, never a mailbox: deriving it from the master's would publish whose it is and route mail there. */
    private static String virtualEmail() {
        return random(8) + "_virtual@" + random(10) + ".com";
    }

    private static String random(int length) {
        StringBuilder out = new StringBuilder(length);
        while (out.length() < length) {
            out.append(Long.toString(Math.abs(RANDOM.nextLong()), 36));
        }
        return out.substring(0, length);
    }

    private User master(Long masterId) {
        User master = users.findById(masterId).orElseThrow(() -> new IllegalArgumentException("no such user"));
        if (master.getType() != UserType.PRIMARY) {
            throw new NotAMasterAccountException("a sub-account cannot have sub-accounts");
        }
        return master;
    }

    private void record(Long masterId, AuthEventType type, Long subId, String ipAddress) {
        authEvents.save(UserAuthEvent.builder().userId(masterId).eventType(type).outcome(AuthOutcome.SUCCESS)
                .ipAddress(ipAddress).metadata("{\"subAccountId\":" + subId + "}").build());
    }
}
