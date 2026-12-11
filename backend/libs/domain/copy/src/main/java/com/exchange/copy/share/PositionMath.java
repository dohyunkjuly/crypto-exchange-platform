package com.exchange.copy.share;

import com.exchange.copy.position.CopyPosition;
import com.exchange.spot.trade.SpotTrade;
import java.math.BigInteger;

public final class PositionMath {

    private PositionMath() {
    }

    public static long apply(CopyPosition position, SpotTrade trade, Long account, Long base, Long quote) {
        long realized = 0;
        if (account.equals(trade.getBuyerUserId())) {
            long received = trade.getQuantity() - feeIn(base, trade.getBuyerFeeAssetId(), trade.getBuyerFee());
            long paid = trade.getQuoteQuantity() + feeIn(quote, trade.getBuyerFeeAssetId(), trade.getBuyerFee());
            position.setQuantity(position.getQuantity() + received);
            position.setCost(position.getCost() + paid);
        } else {
            long sold = trade.getQuantity();
            long proceeds = trade.getQuoteQuantity() - feeIn(quote, trade.getSellerFeeAssetId(), trade.getSellerFee());
            // More sold than counted: the excess had no cost here, so the whole cost goes and the rest is profit.
            long costOut = position.getQuantity() == 0 || sold >= position.getQuantity() ? position.getCost()
                    : BigInteger.valueOf(position.getCost()).multiply(BigInteger.valueOf(sold))
                            .divide(BigInteger.valueOf(position.getQuantity())).longValueExact();
            realized = proceeds - costOut;
            position.setQuantity(Math.max(0, position.getQuantity() - sold));
            position.setCost(position.getCost() - costOut);
        }
        position.setLastSequence(trade.getSequence());
        return realized;
    }

    private static long feeIn(Long asset, Long feeAsset, long fee) {
        return asset.equals(feeAsset) ? fee : 0;
    }
}
