package com.exchange.marketdata.tape;

import java.time.Instant;

public record PublicTrade(long sequence,
                          long price,
                          long quantity,
                          long quoteQuantity,
                          String takerSide,
                          Instant executedAt) {
}
