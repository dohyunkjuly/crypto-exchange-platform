package com.exchange.marketdata.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.marketdata.ticker.Ticker;
import com.exchange.marketdata.ticker.TickerSnapshot;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TickerPublisherTest {

    private static final String SYMBOL = "BTCUSDT";

    @Mock
    private TickerSnapshot cache;

    @Mock
    private MarketFanout sockets;

    private TickerPublisher publisher() {
        return new TickerPublisher(new TickerChannel(cache), sockets);
    }

    private static Ticker ticker(long lastPrice, long volume) {
        return new Ticker(SYMBOL, 100, 110, 90, lastPrice, 5, 500, volume, volume, 7,
                Instant.EPOCH, Instant.EPOCH.plusSeconds(86_400));
    }

    @Test
    void pushesTheSummaryToEverySubscriberWhenItMoves() {
        Subscription watching = Subscription.of(TickerChannel.NAME, SYMBOL);
        when(sockets.watched(TickerChannel.NAME)).thenReturn(Set.of(watching));
        when(cache.of(SYMBOL)).thenReturn(Optional.of(ticker(105, 10)),
                Optional.of(ticker(107, 12)));

        TickerPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();

        verify(sockets, times(2)).broadcast(any(), any());
    }

    @Test
    void anUnchangedSummaryIsNotResent() {
        when(sockets.watched(TickerChannel.NAME))
                .thenReturn(Set.of(Subscription.of(TickerChannel.NAME, SYMBOL)));
        when(cache.of(SYMBOL)).thenReturn(Optional.of(ticker(105, 10)));

        TickerPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();
        publisher.publish();

        verify(sockets, times(1)).broadcast(any(), any());
    }

    @Test
    void volumeMovingAtAnUnchangedPriceStillPublishes() {
        when(sockets.watched(TickerChannel.NAME))
                .thenReturn(Set.of(Subscription.of(TickerChannel.NAME, SYMBOL)));
        when(cache.of(SYMBOL)).thenReturn(Optional.of(ticker(105, 10)),
                Optional.of(ticker(105, 13)));

        TickerPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();

        verify(sockets, times(2)).broadcast(any(), any());
    }

    @Test
    void nothingWatchedIsNoWork() {
        when(sockets.watched(TickerChannel.NAME)).thenReturn(Set.of());

        publisher().publish();

        verify(sockets, never()).broadcast(any(), any());
        verify(cache, never()).of(any());
    }

    @Test
    void subscribingYieldsTheCurrentSummaryImmediately() {
        when(cache.of(SYMBOL)).thenReturn(Optional.of(ticker(105, 10)));

        assertThat(new TickerChannel(cache)
                .initialFrame(Subscription.of(TickerChannel.NAME, SYMBOL)))
                .isPresent();
    }
}
