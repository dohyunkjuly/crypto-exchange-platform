package com.exchange.copy.leader;

import com.exchange.copy.follow.CopyCloseService;
import com.exchange.copy.leader.exception.LeaderExceptions.AlreadyLeaderException;
import com.exchange.copy.leader.exception.LeaderExceptions.DisplayNameTakenException;
import com.exchange.copy.leader.exception.LeaderExceptions.LeaderNotFoundException;
import com.exchange.copy.leader.exception.LeaderExceptions.LeaderStatusException;
import com.exchange.copy.leader.exception.LeaderExceptions.NotALeaderException;
import com.exchange.copy.follow.CopyFollowRepository;
import com.exchange.copy.follow.FollowStatus;
import com.exchange.copy.leader.CopyLeader;
import com.exchange.copy.leader.CopyLeaderRepository;
import com.exchange.copy.leader.LeaderStatus;
import com.exchange.common.id.Ulid;
import com.exchange.user.identity.SubPurpose;
import com.exchange.user.subaccount.SubAccountService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CopyLeaderService {

    public record Listed(CopyLeader leader, long followers) {
    }

    private static final int NAME_MIN = 3;
    private static final int NAME_MAX = 40;

    private final CopyLeaderRepository leaders;
    private final CopyFollowRepository follows;
    private final SubAccountService subAccounts;

    public CopyLeaderService(CopyLeaderRepository leaders, CopyFollowRepository follows,
                             SubAccountService subAccounts) {
        this.leaders = leaders;
        this.follows = follows;
        this.subAccounts = subAccounts;
    }

    @Transactional(readOnly = true)
    public List<Listed> listActive() {
        return leaders.findByStatusOrderByCreatedAtAsc(LeaderStatus.ACTIVE).stream().map(this::listed).toList();
    }

    @Transactional(readOnly = true)
    public Listed getActive(UUID leaderId) {
        return leaders.findById(leaderId).filter(l -> l.getStatus() == LeaderStatus.ACTIVE).map(this::listed)
                .orElseThrow(() -> new LeaderNotFoundException("no leader " + leaderId));
    }

    @Transactional(readOnly = true)
    public Optional<Listed> mine(Long userId) {
        return leaders.findByUserId(userId).map(this::listed);
    }

    @Transactional
    public CopyLeader apply(Long userId, String displayName, String bio, String ipAddress) {
        String name = displayName == null ? "" : displayName.trim();
        if (name.length() < NAME_MIN || name.length() > NAME_MAX) {
            throw new IllegalArgumentException("a display name is " + NAME_MIN + " to " + NAME_MAX + " characters");
        }
        String about = bio == null || bio.isBlank() ? null : bio.trim();
        Optional<CopyLeader> before = leaders.findByUserId(userId);
        if (leaders.findByDisplayName(name).filter(l -> !l.getUserId().equals(userId)).isPresent()) {
            throw new DisplayNameTakenException("that display name is taken");
        }
        CopyLeader leader;
        if (before.isEmpty()) {
            leader = new CopyLeader(Ulid.randomUuid(), userId, name, about);
        } else {
            leader = before.get();
            if (leader.getStatus() != LeaderStatus.CLOSED) {
                throw new AlreadyLeaderException("this account already leads");
            }
            leader.setDisplayName(name);
            leader.setBio(about);
            leader.setStatus(LeaderStatus.ACTIVE);
            leader.setReviewedBy(null);
            leader.setReviewedAt(null);
            leader.setReviewReason(null);
        }
        if (leader.getLeadUserId() == null) {
            leader.setLeadUserId(subAccounts.createForCopyTrading(userId, SubPurpose.LEAD, name, ipAddress).getId());
        }
        return leaders.save(leader);
    }

    @Transactional
    public CopyLeader suspend(Long adminId, UUID leaderId, String reason) {
        return reviewed(in(leaderId, LeaderStatus.ACTIVE), LeaderStatus.SUSPENDED, adminId, reason);
    }

    @Transactional
    public CopyLeader reinstate(Long adminId, UUID leaderId) {
        return reviewed(in(leaderId, LeaderStatus.SUSPENDED), LeaderStatus.ACTIVE, adminId, null);
    }

    @Transactional
    public CopyLeader setPortfolioShown(Long userId, boolean shown) {
        CopyLeader leader = leaders.findByUserId(userId)
                .orElseThrow(() -> new NotALeaderException("this account does not lead"));
        leader.setShowPortfolio(shown);
        return leaders.save(leader);
    }

    /** The caller has checked the lead account is flat first ({@code CopyCloseService.requireFlat}). */
    @Transactional
    public CopyLeader close(Long userId) {
        CopyLeader leader = leaders.findByUserId(userId)
                .orElseThrow(() -> new NotALeaderException("this account does not lead"));
        if (leader.getStatus() != LeaderStatus.ACTIVE) {
            throw new LeaderStatusException("only an active leader can stop leading");
        }
        leader.setStatus(LeaderStatus.CLOSED);
        return leaders.save(leader);
    }

    private CopyLeader in(UUID leaderId, LeaderStatus expected) {
        CopyLeader leader = leaders.findById(leaderId)
                .orElseThrow(() -> new LeaderNotFoundException("no leader " + leaderId));
        if (leader.getStatus() != expected) {
            throw new LeaderStatusException("this leader is " + leader.getStatus() + ", not " + expected);
        }
        return leader;
    }

    private CopyLeader reviewed(CopyLeader leader, LeaderStatus status, Long adminId, String reason) {
        leader.setStatus(status);
        leader.setReviewedBy(adminId);
        leader.setReviewedAt(Instant.now());
        leader.setReviewReason(reason);
        return leaders.save(leader);
    }

    private Listed listed(CopyLeader leader) {
        return new Listed(leader, follows.countByLeaderIdAndStatus(leader.getId(), FollowStatus.ACTIVE));
    }
}
