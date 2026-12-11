package com.exchange.spot.copy.copy;

import com.exchange.common.money.Money;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyMode;
import com.exchange.copy.leadorder.CopyLeadOrder;
import com.exchange.copy.order.CopyOrderReason;
import com.exchange.spot.order.OrderType;
import com.exchange.spot.order.Side;
import com.exchange.spot.order.TimeInForce;
import com.exchange.spot.symbol.SpotSymbol;
import java.math.BigInteger;

public final class CopySizing {

    private CopySizing() {
    }

    public sealed interface Plan permits Place, Skip, Fail {
    }

    public record Place(Side side, OrderType type, TimeInForce timeInForce, Long price, long quantity) implements Plan {
    }

    public record Skip(CopyOrderReason reason) implements Plan {
    }

    public record Fail(CopyOrderReason reason) implements Plan {
    }

    public static Plan plan(CopyFollow follow, CopyLeadOrder lead, SpotSymbol market, long quoteAvailable,
                            long baseHeld, int capBps) {
        long share = share(lead);
        return lead.getSide() == Side.BUY
                ? buy(follow, lead, market, quoteAvailable, share, capBps)
                : sell(market, baseHeld, share);
    }

    static long share(CopyLeadOrder lead) {
        return BigInteger.valueOf(lead.getFraction()).multiply(BigInteger.valueOf(lead.filledAmount()))
                .divide(BigInteger.valueOf(lead.getAmount())).min(BigInteger.valueOf(CopyLeadOrder.WHOLE))
                .longValueExact();
    }

    private static Plan buy(CopyFollow follow, CopyLeadOrder lead, SpotSymbol market, long quoteAvailable,
                            long share, int capBps) {
        if (quoteAvailable <= 0) {
            return new Fail(CopyOrderReason.INSUFFICIENT_BALANCE);
        }
        long cost = follow.getMode() == CopyMode.FIXED_RATIO
                ? portion(quoteAvailable, share)
                : Math.min(follow.getAmountPerOrder(), quoteAvailable);

        long average = Money.divide(lead.getFilledQuoteQuantity(), lead.getFilledQuantity());
        long capped = average + Money.applyBps(average, capBps);
        long price = capped - capped % market.getPriceTick();
        if (price <= 0) {
            return new Fail(CopyOrderReason.BELOW_MINIMUM);
        }
        // Down to the step: the order must never cost more than what was set aside for it.
        long quantity = Money.divide(cost, price);
        quantity -= quantity % market.getQtyStep();
        if (!market.isValidQuantity(false, quantity) || !market.meetsNotional(price, quantity)) {
            return new Fail(CopyOrderReason.BELOW_MINIMUM);
        }
        return new Place(Side.BUY, OrderType.LIMIT, TimeInForce.IOC, price, quantity);
    }

    private static Plan sell(SpotSymbol market, long baseHeld, long share) {
        if (baseHeld <= 0) {
            return new Skip(CopyOrderReason.NOTHING_TO_SELL);
        }
        long step = market.getMarketQtyStep() != null ? market.getMarketQtyStep() : market.getQtyStep();
        long quantity = portion(baseHeld, share);
        quantity -= quantity % step;
        if (!market.isValidQuantity(true, quantity)) {
            return new Fail(CopyOrderReason.BELOW_MINIMUM);
        }
        return new Place(Side.SELL, OrderType.MARKET, null, null, quantity);
    }

    private static long portion(long amount, long share) {
        if (share >= CopyLeadOrder.WHOLE) {
            return amount;
        }
        return BigInteger.valueOf(amount).multiply(BigInteger.valueOf(share))
                .divide(BigInteger.valueOf(CopyLeadOrder.WHOLE)).longValueExact();
    }
}
