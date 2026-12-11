package com.exchange.bff.copy.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import com.exchange.copy.share.ShareTrigger;
import com.exchange.copy.follow.CloseReason;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyMode;
import com.exchange.copy.follow.FollowStatus;
import com.exchange.copy.order.CopyOrderReason;
import com.exchange.copy.order.CopyOrderStatus;
import com.exchange.spot.order.Side;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class CopyViews {

    private static final String AMOUNT = "\\d+(\\.\\d+)?";

    private CopyViews() {
    }

    public record Terms(String quoteAsset, String minFixedRatioAmount, String minFixedAmount, int profitShareBps,
                        int maxCopies, int maxFollowers, int failureLimit, String leadMinBalance) {
    }

    /** A leader as followers see one: never an email address or a customer id. */
    public record Leader(UUID id, String displayName, String bio, long followers, boolean accepting, Instant since,
                         boolean portfolioShown, int profitShareBps, Stats stats) {
    }

    public record Stats(Window days7, Window days30, Window days90, String copySuccessRate, String fundsCopying,
                        List<SeriesPoint> series, Instant asOf) {
    }

    public record SeriesPoint(LocalDate day, String value) {
    }

    public record Window(@JsonProperty("return") String return_, String pnl, String maxDrawdown) {
    }

    public record Leaders(List<Leader> leaders, Terms terms) {
    }

    public record LeaderProfile(Leader leader, Terms terms, String leadingBalance, Portfolio portfolio) {
    }

    public record Portfolio(List<Position> holdings) {
    }

    public record Position(String asset, String amount, String value) {
    }

    public record LeadTrade(Instant time, String symbol, Side side, String price, String quantity, String quoteQuantity) {
    }

    public record PortfolioRequest(boolean shown) {
    }

    public record FollowRequest(@NotNull UUID followId, @NotNull UUID leaderId, @NotNull CopyMode mode,
                                @Pattern(regexp = AMOUNT) String amountPerOrder,
                                @NotNull @Min(CopyFollow.MIN_SLIPPAGE_CAP_BPS) @Max(CopyFollow.MAX_SLIPPAGE_CAP_BPS)
                                Integer slippageCapBps,
                                @NotBlank @Pattern(regexp = AMOUNT) String amount) {
    }

    public record FundsRequest(@NotNull UUID transferId, @NotBlank @Pattern(regexp = AMOUNT) String amount) {
    }

    public record Holding(String asset, String available, String locked) {
    }

    public record Follow(UUID id, UUID leaderId, String leaderName, CopyMode mode, String amountPerOrder,
                         int slippageCapBps, FollowStatus status, CloseReason closeReason, int failuresInRow, int profitShareBps,
                         String realizedProfit, String sharedProfit, String value, Instant createdAt, Instant closedAt,
                         List<Holding> holdings) {
    }

    public record ApplyRequest(@NotBlank @Size(min = 3, max = 40) String displayName, @Size(max = 500) String bio,
                               boolean showPortfolio, @NotNull UUID transferId,
                               @NotBlank @Pattern(regexp = AMOUNT) String amount) {
    }

    public record LeadWithdrawRequest(@NotNull UUID transferId, @NotBlank String asset,
                                      @NotBlank @Pattern(regexp = AMOUNT) String amount) {
    }

    /** {@code status} is what the customer is told, not the row's: a staff suspension is never named. */
    public record MyLead(UUID id, String displayName, String bio, LeadState status, long followers,
                         boolean hasAccount, boolean portfolioShown, String earned, List<Holding> holdings) {
    }

    public enum LeadState { ACTIVE, UNAVAILABLE, CLOSED }

    public record LeadPage(MyLead lead, String quoteAsset, String minBalance, String maxBalance) {
    }

    public record CopyLine(UUID id, String symbol, Side side, CopyOrderStatus status, CopyOrderReason reason,
                           UUID orderId, boolean closing, Instant createdAt, String filled, String averagePrice,
                           String total) {
    }

    public record ShareLine(UUID id, ShareTrigger trigger, String due, String paid, Instant createdAt) {
    }

    public record FollowDetail(Follow follow) {
    }
}
