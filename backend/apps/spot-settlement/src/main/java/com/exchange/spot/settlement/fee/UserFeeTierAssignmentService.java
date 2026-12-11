package com.exchange.spot.settlement.fee;

import com.exchange.fee.FeeProduct;
import com.exchange.fee.usertier.UserFeeTier;
import com.exchange.fee.usertier.UserFeeTierRepository;
import com.exchange.fee.tier.FeeTier;
import com.exchange.fee.tier.FeeTierRepository;
import com.exchange.fee.volume.UserDailyVolumeRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserFeeTierAssignmentService {

    private final UserDailyVolumeRepository volumes;
    private final UserFeeTierRepository userTiers;
    private final FeeTierRepository tiers;

    public UserFeeTierAssignmentService(UserDailyVolumeRepository volumes, UserFeeTierRepository userTiers,
                                        FeeTierRepository tiers) {
        this.volumes = volumes;
        this.userTiers = userTiers;
        this.tiers = tiers;
    }

    @Transactional
    public UserFeeTier assign(Long masterId, Collection<Long> family, FeeProduct product,
                              LocalDate from, LocalDate to, Instant now) {
        long volume = volumes.sumVolume(family, product, from, to);
        int level = tiers.findHighestReached(product, volume).map(FeeTier::getLevel).orElse(0);
        UserFeeTier tier = userTiers.findByUserIdAndProduct(masterId, product)
                .orElseGet(() -> new UserFeeTier(masterId, product));
        tier.assign(level, volume, from, to, now);
        return userTiers.save(tier);
    }
}
