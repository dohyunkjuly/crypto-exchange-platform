package com.exchange.spot.openapi.ws.bookticker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthLevel;
import com.exchange.marketdata.depth.DepthService;
import com.exchange.marketdata.stream.MarketFanout;
import com.exchange.marketdata.stream.Subscription;
import com.exchange.marketdata.stream.WsMessage;
import com.exchange.spot.openapi.markets.dto.BookTickerView;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BookTickerPublisherTest {

    private static final String SYMBOL = "BTCUSDT";
    private static final long ONE = 100_000_000L;
    private static final Subscription WATCHING = Subscription.of(BookTickerChannel.NAME, SYMBOL);

    @Mock
    private DepthService depth;

    @Mock
    private MarketFanout sockets;

    private BookTickerPublisher publisher() {
        when(sockets.watched(BookTickerChannel.NAME)).thenReturn(Set.of(WATCHING));
        return new BookTickerPublisher(new BookTickerChannel(depth), sockets);
    }

    private static Optional<Depth> book(long bidQuantity, long sequence) {
        return Optional.of(new Depth(SYMBOL, List.of(new DepthLevel(100 * ONE, bidQuantity)),
                List.of(new DepthLevel(101 * ONE, ONE)), sequence));
    }

    @Test
    @DisplayName("a change deeper in the book moves the sequence but not the top, so nothing is sent")
    void anUnchangedTopIsNotResent() {
        when(depth.of(Market.SPOT, SYMBOL, 1)).thenReturn(book(ONE, 1), book(ONE, 2), book(ONE, 3));

        BookTickerPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();
        publisher.publish();

        verify(sockets, times(1)).broadcast(any(), any());
    }

    @Test
    @DisplayName("the quantity at an unchanged best price moving is a new frame, carrying the new quantity")
    void aChangedTopIsSent() {
        when(depth.of(Market.SPOT, SYMBOL, 1)).thenReturn(book(ONE, 1), book(3 * ONE, 2));

        BookTickerPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();

        ArgumentCaptor<WsMessage<?>> frames = ArgumentCaptor.forClass(WsMessage.class);
        verify(sockets, times(2)).broadcast(eq(WATCHING), frames.capture());
        assertThat(frames.getValue().type()).isEqualTo("bookTicker");
        assertThat(frames.getValue().data()).isEqualTo(new BookTickerView(SYMBOL, 2, "100", "3", "101", "1"));
    }

    @Test
    @DisplayName("two subscriptions to one market both get the frame, from one read of the book")
    void everySubscriptionOfAMarketIsSent() {
        Subscription other = new Subscription(BookTickerChannel.NAME, SYMBOL, "", "0.1");
        when(depth.of(Market.SPOT, SYMBOL, 1)).thenReturn(book(ONE, 1));

        BookTickerPublisher publisher = publisher();
        when(sockets.watched(BookTickerChannel.NAME)).thenReturn(Set.of(WATCHING, other));
        publisher.publish();

        verify(sockets).broadcast(eq(WATCHING), any());
        verify(sockets).broadcast(eq(other), any());
        verify(depth, times(1)).of(Market.SPOT, SYMBOL, 1);
    }

    @Test
    @DisplayName("the book emptying is sent once, as nulls")
    void anEmptiedBookIsSent() {
        when(depth.of(Market.SPOT, SYMBOL, 1)).thenReturn(book(ONE, 1), Optional.empty(), Optional.empty());

        BookTickerPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();
        publisher.publish();

        ArgumentCaptor<WsMessage<?>> frames = ArgumentCaptor.forClass(WsMessage.class);
        verify(sockets, times(2)).broadcast(eq(WATCHING), frames.capture());
        assertThat(frames.getValue().data()).isEqualTo(BookTickerView.empty(SYMBOL));
    }
}
