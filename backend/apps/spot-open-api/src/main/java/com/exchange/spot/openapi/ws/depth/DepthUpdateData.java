package com.exchange.spot.openapi.ws.depth;

import java.util.List;

public record DepthUpdateData(String symbol, long firstSequence, long lastSequence,
                              List<List<String>> bids, List<List<String>> asks) {
}
