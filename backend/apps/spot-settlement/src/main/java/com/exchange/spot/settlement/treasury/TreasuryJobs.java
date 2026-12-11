package com.exchange.spot.settlement.treasury;

import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.wallet.treasury.FeeRollupService;
import com.exchange.wallet.treasury.FeeSweepService;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TreasuryJobs {

    private static final Logger log = LoggerFactory.getLogger(TreasuryJobs.class);

    private final FeeSweepService sweeps;
    private final FeeRollupService rollup;
    private final UserRepository users;
    private final String feeAccountEmail;
    private volatile Long feeAccountId;

    public TreasuryJobs(FeeSweepService sweeps, FeeRollupService rollup, UserRepository users,
                        @Value("${exchange.treasury.fee-account-email}") String feeAccountEmail) {
        this.sweeps = sweeps;
        this.rollup = rollup;
        this.users = users;
        this.feeAccountEmail = feeAccountEmail;
    }

    @Scheduled(fixedDelayString = "${exchange.treasury.sweep-interval-ms}")
    public void sweep() {
        Instant now = Instant.now();
        for (Long assetId : sweeps.assetsWithFees()) {
            try {
                sweeps.sweep(feeAccountId(), assetId, now);
            } catch (RuntimeException e) {
                log.warn("fee sweep failed for asset {}", assetId, e);
            }
        }
    }

    @Scheduled(fixedDelayString = "${exchange.treasury.rollup-interval-ms}")
    public void rollUp() {
        try {
            int hours = rollup.rollUpClosedHours(Instant.now());
            if (hours > 0) {
                log.info("summarised {} closed hour(s) of fee flow", hours);
            }
        } catch (RuntimeException e) {
            log.warn("fee rollup failed; the next run resumes from the same hour", e);
        }
    }

    @Scheduled(cron = "${exchange.treasury.verify-cron}", zone = "UTC")
    public void verify() {
        for (FeeSweepService.FeeCheck check : sweeps.verify(feeAccountId(), Instant.now())) {
            if (!check.summariesAgree()) {
                log.error("fee summaries disagree with the ledger for asset {}: {} summarised, "
                        + "{} in the ledger. Re-roll the affected hours; the next sweep corrects itself.",
                        check.assetId(), check.viaSummaries(), check.fromLedger());
            }
            if (!check.withinWhatWasEarned()) {
                log.error("the sweep has credited more of asset {} than customers paid: {} swept, "
                        + "{} earned.",
                        check.assetId(), check.swept(), check.fromLedger());
            }
        }
    }

    private Long feeAccountId() {
        Long id = feeAccountId;
        if (id == null) {
            id = users.findByEmail(feeAccountEmail).map(User::getId).orElseThrow(
                    () -> new IllegalStateException(feeAccountEmail + " is missing; see V8__system_accounts.sql"));
            feeAccountId = id;
        }
        return id;
    }
}
