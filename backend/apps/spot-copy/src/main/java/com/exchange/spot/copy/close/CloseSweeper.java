package com.exchange.spot.copy.close;

import com.exchange.copy.follow.CopyCloseService;
import com.exchange.copy.follow.CloseReason;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyFollowRepository;
import com.exchange.copy.follow.FollowStatus;
import com.exchange.copy.leader.CopyLeaderRepository;
import com.exchange.copy.leader.LeaderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CloseSweeper {

    private static final Logger log = LoggerFactory.getLogger(CloseSweeper.class);

    private final CopyFollowRepository follows;
    private final CopyLeaderRepository leaders;
    private final CopyCloseService closes;

    public CloseSweeper(CopyFollowRepository follows, CopyLeaderRepository leaders, CopyCloseService closes) {
        this.follows = follows;
        this.leaders = leaders;
        this.closes = closes;
    }

    @Scheduled(fixedDelayString = "${exchange.copy.close-sweep-ms}")
    public void sweep() {
        for (CopyFollow follow : follows.findActiveOfLeadersNoLongerLeading()) {
            try {
                CloseReason reason = leaders.findById(follow.getLeaderId())
                        .filter(l -> l.getStatus() == LeaderStatus.SUSPENDED).isPresent()
                        ? CloseReason.LEADER_SUSPENDED : CloseReason.LEADER_CLOSED;
                closes.begin(follow.getId(), reason);
            } catch (RuntimeException e) {
                log.warn("could not start closing follow {} of a leader no longer leading", follow.getId(), e);
            }
        }
        for (CopyFollow follow : follows.findByStatus(FollowStatus.CLOSING)) {
            try {
                if (closes.finishIfSettled(follow.getId())) {
                    log.info("follow {} closed and returned to its owner", follow.getId());
                }
            } catch (RuntimeException e) {
                log.warn("could not finish closing follow {}", follow.getId(), e);
            }
        }
    }
}
