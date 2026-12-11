package com.exchange.marketdata.depth;

import java.util.List;
import java.util.Optional;

public interface DepthGroupings {
    Optional<List<Long>> groupingsOf(String symbol);
}
