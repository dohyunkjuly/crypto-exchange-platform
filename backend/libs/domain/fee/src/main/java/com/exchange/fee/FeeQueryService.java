package com.exchange.fee;

import com.exchange.fee.override.UserFeeOverride;
import com.exchange.fee.override.UserFeeOverrideRepository;
import com.exchange.fee.tier.FeeTier;
import com.exchange.fee.tier.FeeTierRepository;
import com.exchange.fee.usertier.UserFeeTier;
import com.exchange.fee.usertier.UserFeeTierRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FeeQueryService {

    private static final int BASE_TIER_LEVEL = 0;

    private final UserFeeOverrideRepository overrides;
    private final UserFeeTierRepository userTiers;
    private final FeeTierRepository tiers;

    public FeeQueryService(UserFeeOverrideRepository overrides, UserFeeTierRepository userTiers,
                           FeeTierRepository tiers) {
        this.overrides = overrides;
        this.userTiers = userTiers;
        this.tiers = tiers;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void verifyBaseTier() {
        if (tiers.findByProductAndLevel(FeeProduct.SPOT, BASE_TIER_LEVEL).isEmpty()) {
            throw new IllegalStateException("fee_tiers has no SPOT level 0 row, so no order could "
                    + "be priced. Publish a fee schedule (db/seed/R__fee_schedule.sql is the dev "
                    + "one), then start again.");
        }
    }

    public FeeRates ratesFor(Long userId, FeeProduct product) {
        return summaryFor(userId, null, product).rates();
    }

    public FeeRates ratesFor(Long userId, Long masterId, FeeProduct product) {
        return summaryFor(userId, masterId, product).rates();
    }

    public Map<Long, FeeRates> ratesFor(Collection<Long> payerIds, FeeProduct product) {
        Instant now = Instant.now();
        Map<Long, FeeRates> rates = new HashMap<>();
        for (UserFeeOverride override : overrides.findByUserIdInAndProduct(payerIds, product)) {
            if (override.isEffective(now)) {
                rates.put(override.getUserId(), override.rates());
            }
        }
        Map<Integer, FeeRates> byLevel = new HashMap<>();
        for (FeeTier tier : tiers.findByProductOrderByLevelAsc(product)) {
            byLevel.put(tier.getLevel(), tier.rates());
        }
        Map<Long, Integer> levels = new HashMap<>();
        for (UserFeeTier held : userTiers.findByUserIdInAndProduct(payerIds, product)) {
            levels.put(held.getUserId(), held.getTierLevel());
        }
        for (Long payer : payerIds) {
            if (rates.containsKey(payer)) {
                continue;
            }
            int level = levels.getOrDefault(payer, BASE_TIER_LEVEL);
            FeeRates tier = byLevel.get(level);
            if (tier == null) {
                throw new IllegalStateException("no " + product + " fee tier configured for level " + level);
            }
            rates.put(payer, tier);
        }
        return rates;
    }

    public UserFeeSummary summaryFor(Long userId, FeeProduct product) {
        return summaryFor(userId, null, product);
    }

    public UserFeeSummary summaryFor(Long userId, Long masterId, FeeProduct product) {
        Instant now = Instant.now();
        Long payer = masterId != null ? masterId : userId;

        Optional<UserFeeOverride> override = overrides.findByUserIdAndProduct(payer, product)
                .filter(granted -> granted.isEffective(now));
        if (override.isPresent()) {
            return new UserFeeSummary(override.get().rates(), null, null, true);
        }

        int level = userTiers.findByUserIdAndProduct(payer, product)
                .map(UserFeeTier::getTierLevel)
                .orElse(BASE_TIER_LEVEL);
        FeeTier tier = tiers.findByProductAndLevel(product, level)
                .orElseThrow(() -> new IllegalStateException(
                        "no " + product + " fee tier configured for level " + level));
        return new UserFeeSummary(tier.rates(), tier.getLevel(), tier.getName(), false);
    }

    public record UserFeeSummary(FeeRates rates, Integer tierLevel, String tierName,
                                 boolean custom) {
    }
}
