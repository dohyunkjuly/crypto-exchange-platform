package com.exchange.bff.common.security;

import com.exchange.bff.common.errors.BffHttpErrorCode;
import com.exchange.copy.leader.CopyLeadAccountService;
import com.exchange.copy.leader.exception.LeaderExceptions.NotALeaderException;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import org.springframework.stereotype.Component;

/**
 * Only a lead account can be named, by a fixed word, never an id a client could point at someone else's.
 * The gate still reads the session's customer: a sub-account's verification is its master's.
 */
@Component
public class TradingAccounts {

    public static final String HEADER = "X-Trading-Account";
    public static final String PARAMETER = "account";
    private static final String LEAD = "lead";

    private final CopyLeadAccountService leadAccounts;
    private final UserRepository users;

    public TradingAccounts(CopyLeadAccountService leadAccounts, UserRepository users) {
        this.leadAccounts = leadAccounts;
        this.users = users;
    }

    public User resolve(User signedIn, String named) {
        if (named == null || named.isBlank()) {
            return signedIn;
        }
        if (!LEAD.equals(named)) {
            throw new ApiException(BffHttpErrorCode.NOT_A_LEADER);
        }
        try {
            return users.findById(leadAccounts.accountId(signedIn.getId()))
                    .orElseThrow(() -> new ApiException(BffHttpErrorCode.NOT_A_LEADER));
        } catch (NotALeaderException e) {
            throw new ApiException(BffHttpErrorCode.NOT_A_LEADER);
        }
    }
}
