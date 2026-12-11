package com.exchange.marketdata.depth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.marketdata.candle.Market;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DepthServiceTest {

    private static final String SYMBOL = "BTCUSDT";
    private static final long ONE = 100_000_000L;

    @Mock
    private DepthRepository books;

    private DepthService service() {
        return new DepthService(books);
    }

    @Test
    void reachingPastThePrecomputedTopFallsBackToTheFullLadder() {
        when(books.findFull(Market.SPOT, SYMBOL)).thenReturn(Optional.of(
                DepthBookFixture.full(Market.SPOT, SYMBOL, 11,
                        DepthBookFixture.levels(String.valueOf(100 * ONE), ONE), Map.of())));

        Depth depth = service()
                .of(Market.SPOT, SYMBOL, DepthBook.TOP_LEVELS + 1).orElseThrow();

        assertThat(depth.bids()).containsExactly(new DepthLevel(100 * ONE, ONE));
        verify(books, never()).findTop(any(), anyString());
    }
}
