package com.exchange.fee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.exchange.fee.FeeQueryService.UserFeeSummary;
import com.exchange.fee.override.UserFeeOverride;
import com.exchange.fee.override.UserFeeOverrideRepository;
import com.exchange.fee.tier.FeeTier;
import com.exchange.fee.tier.FeeTierRepository;
import com.exchange.fee.usertier.UserFeeTier;
import com.exchange.fee.usertier.UserFeeTierRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class FeeQueryServiceTest {

    private static final long USER = 42L;

    @Mock
    private UserFeeOverrideRepository overrides;

    @Mock
    private UserFeeTierRepository userTiers;

    @Mock
    private FeeTierRepository tiers;

    private FeeQueryService service() {
        return new FeeQueryService(overrides, userTiers, tiers);
    }

    @Test
    void anEffectiveOverrideBeatsTheTierEntirely() {
        when(overrides.findByUserIdAndProduct(USER, FeeProduct.SPOT))
                .thenReturn(Optional.of(new UserFeeOverride(USER, FeeProduct.SPOT, -5, 3)));

        UserFeeSummary summary = service().summaryFor(USER, FeeProduct.SPOT);

        assertThat(summary.rates()).isEqualTo(new FeeRates(-5, 3));
        assertThat(summary.custom()).isTrue();
        verify(tiers, never()).findByProductAndLevel(eq(FeeProduct.SPOT), anyInt());
    }

    @Test
    void anExpiredOverrideIsIgnoredAndTheTierApplies() {
        UserFeeOverride expired = new UserFeeOverride(USER, FeeProduct.SPOT, -5, 3);
        ReflectionTestUtils.setField(expired, "expiresAt",
                Instant.now().minus(Duration.ofDays(1)));
        when(overrides.findByUserIdAndProduct(USER, FeeProduct.SPOT))
                .thenReturn(Optional.of(expired));
        when(userTiers.findByUserIdAndProduct(USER, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(tiers.findByProductAndLevel(FeeProduct.SPOT, 0)).thenReturn(Optional.of(tier(0, "Base", -2, 10)));

        UserFeeSummary summary = service().summaryFor(USER, FeeProduct.SPOT);

        assertThat(summary.rates()).isEqualTo(new FeeRates(-2, 10));
        assertThat(summary.custom()).isFalse();
    }

    @Test
    void aSubPaysItsMastersOverride() {
        long master = 7L;
        when(overrides.findByUserIdAndProduct(master, FeeProduct.SPOT))
                .thenReturn(Optional.of(new UserFeeOverride(master, FeeProduct.SPOT, 1, 4)));

        UserFeeSummary summary = service().summaryFor(USER, master, FeeProduct.SPOT);

        assertThat(summary.rates()).isEqualTo(new FeeRates(1, 4));
        assertThat(summary.custom()).isTrue();
        assertThat(service().ratesFor(USER, master, FeeProduct.SPOT)).isEqualTo(new FeeRates(1, 4));
        verify(overrides, never()).findByUserIdAndProduct(USER, FeeProduct.SPOT);
        verifyNoInteractions(userTiers);
    }

    @Test
    void aSubPaysItsMastersTier() {
        long master = 7L;
        when(overrides.findByUserIdAndProduct(master, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(userTiers.findByUserIdAndProduct(master, FeeProduct.SPOT)).thenReturn(Optional.of(userTier(3)));
        when(tiers.findByProductAndLevel(FeeProduct.SPOT, 3)).thenReturn(Optional.of(tier(3, "VIP 3", 7, 8)));

        UserFeeSummary summary = service().summaryFor(USER, master, FeeProduct.SPOT);

        assertThat(summary.rates()).isEqualTo(new FeeRates(7, 8));
        assertThat(summary.tierName()).isEqualTo("VIP 3");
        verify(userTiers, never()).findByUserIdAndProduct(USER, FeeProduct.SPOT);
    }

    @Test
    void aUserWithNoTierRowPaysTheBaseRung() {
        when(overrides.findByUserIdAndProduct(USER, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(userTiers.findByUserIdAndProduct(USER, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(tiers.findByProductAndLevel(FeeProduct.SPOT, 0)).thenReturn(Optional.of(tier(0, "Base", -2, 10)));

        UserFeeSummary summary = service().summaryFor(USER, FeeProduct.SPOT);

        assertThat(summary.rates()).isEqualTo(new FeeRates(-2, 10));
        assertThat(summary.tierLevel()).isZero();
        assertThat(summary.tierName()).isEqualTo("Base");
    }

    @Test
    void anAssignedTierIsUsedInsteadOfTheBaseRung() {
        when(overrides.findByUserIdAndProduct(USER, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(userTiers.findByUserIdAndProduct(USER, FeeProduct.SPOT))
                .thenReturn(Optional.of(userTier(3)));
        when(tiers.findByProductAndLevel(FeeProduct.SPOT, 3)).thenReturn(Optional.of(tier(3, "VIP 3", -4, 6)));

        UserFeeSummary summary = service().summaryFor(USER, FeeProduct.SPOT);

        assertThat(summary.rates()).isEqualTo(new FeeRates(-4, 6));
        assertThat(summary.tierName()).isEqualTo("VIP 3");
    }

    @Test
    void aMissingTierFailsRatherThanChargingNothing() {
        when(overrides.findByUserIdAndProduct(USER, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(userTiers.findByUserIdAndProduct(USER, FeeProduct.SPOT)).thenReturn(Optional.empty());
        when(tiers.findByProductAndLevel(FeeProduct.SPOT, 0)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().summaryFor(USER, FeeProduct.SPOT))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void askedForManyEachGetsWhatTheyWouldGetAlone() {
        long custom = 1L;
        long lapsed = 2L;
        long vip = 3L;
        long plain = 4L;
        List<Long> payers = List.of(custom, lapsed, vip, plain);
        UserFeeOverride expired = new UserFeeOverride(lapsed, FeeProduct.SPOT, -9, 1);
        ReflectionTestUtils.setField(expired, "expiresAt", Instant.now().minus(Duration.ofDays(1)));
        when(overrides.findByUserIdInAndProduct(payers, FeeProduct.SPOT))
                .thenReturn(List.of(new UserFeeOverride(custom, FeeProduct.SPOT, -5, 3), expired));
        UserFeeTier held = userTier(3);
        ReflectionTestUtils.setField(held, "userId", vip);
        when(userTiers.findByUserIdInAndProduct(payers, FeeProduct.SPOT)).thenReturn(List.of(held));
        when(tiers.findByProductOrderByLevelAsc(FeeProduct.SPOT))
                .thenReturn(List.of(tier(0, "Base", -2, 10), tier(3, "VIP 3", -4, 6)));

        assertThat(service().ratesFor(payers, FeeProduct.SPOT)).isEqualTo(Map.of(
                custom, new FeeRates(-5, 3), lapsed, new FeeRates(-2, 10),
                vip, new FeeRates(-4, 6), plain, new FeeRates(-2, 10)));
    }

    @Test
    void askedForManyAMissingTierFailsRatherThanChargingNothing() {
        when(tiers.findByProductOrderByLevelAsc(FeeProduct.SPOT)).thenReturn(List.of());

        assertThatThrownBy(() -> service().ratesFor(List.of(USER), FeeProduct.SPOT))
                .isInstanceOf(IllegalStateException.class);
    }

    private static FeeTier tier(int level, String name, int makerBps, int takerBps) {
        return new FeeTier(FeeProduct.SPOT, level, name, 0, makerBps, takerBps);
    }

    private static UserFeeTier userTier(int level) {
        UserFeeTier assigned = new UserFeeTier(USER, FeeProduct.SPOT);
        ReflectionTestUtils.setField(assigned, "tierLevel", level);
        return assigned;
    }
}
