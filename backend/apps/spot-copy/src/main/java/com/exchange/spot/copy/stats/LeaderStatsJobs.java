package com.exchange.spot.copy.stats;

import com.exchange.copy.leader.CopyLeader;
import com.exchange.copy.leader.CopyLeaderRepository;
import com.exchange.copy.leader.LeaderStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class LeaderStatsJobs {

    private static final Logger log = LoggerFactory.getLogger(LeaderStatsJobs.class);

    private final CopyLeaderRepository leaders;
    private final LeaderStatsService stats;
    private final Valuation valuation;

    LeaderStatsJobs(CopyLeaderRepository leaders, LeaderStatsService stats, Valuation valuation) {
        this.leaders = leaders;
        this.stats = stats;
        this.valuation = valuation;
    }

    @Scheduled(cron = "${exchange.copy.stats-cron}", zone = "UTC")
    public void run() {
        run(Instant.now());
    }

    void run(Instant now) {
        LocalDate day = now.atZone(ZoneOffset.UTC).toLocalDate().minusDays(1);
        Valuation.Prices prices = valuation.at(now);
        int done = 0;
        for (CopyLeader leader : leaders.findByStatusOrderByCreatedAtAsc(LeaderStatus.ACTIVE)) {
            try {
                stats.refresh(leader, day, now, prices);
                done++;
            } catch (RuntimeException e) {
                log.warn("could not refresh the figures of leader {}", leader.getId(), e);
            }
        }
        log.info("refreshed the figures of {} leader(s) for {}", done, day);
    }
}
