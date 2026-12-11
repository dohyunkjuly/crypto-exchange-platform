package com.exchange.marketdata.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.marketdata.depth.DepthGroupings;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthLevel;
import com.exchange.marketdata.depth.DepthService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DepthPublisherTest {

    private static final String SYMBOL = "BTCUSDT";
    private static final long ONE = 100_000_000L;

    @Mock
    private DepthService depth;

    @Mock
    private DepthGroupings catalog;

    @Mock
    private MarketFanout sockets;

    private DepthPublisher publisher() {
        return new DepthPublisher(new DepthChannel(depth, catalog), sockets);
    }

    private static Depth view(long bestBid, long sequence) {
        return new Depth(SYMBOL, List.of(new DepthLevel(bestBid, ONE)), List.of(), sequence);
    }

    @Test
    void aMixOfGroupedAndUngroupedWatchersCostsOneRead() {
        Subscription raw = Subscription.of(DepthChannel.NAME, SYMBOL);
        Subscription grouped = new Subscription(DepthChannel.NAME, SYMBOL, "", "1");
        when(sockets.watched(DepthChannel.NAME)).thenReturn(Set.of(raw, grouped));
        when(depth.views(eq(Market.SPOT), eq(SYMBOL), any(), eq(true), anyInt()))
                .thenReturn(Optional.of(new DepthService.Views(
                        Map.of(ONE, view(101 * ONE, 5)), view(101 * ONE + 25_000_000L, 5))));

        publisher().publish();

        verify(depth, times(1)).views(any(), anyString(), any(), anyBoolean(), anyInt());
        verify(depth, never()).of(any(), anyString(), anyInt());
        verify(depth, never()).grouped(any(), anyString(), anyLong(), anyInt());
    }

    @Test
    void eachSubscriptionReceivesItsOwnView() {
        Subscription raw = Subscription.of(DepthChannel.NAME, SYMBOL);
        Subscription grouped = new Subscription(DepthChannel.NAME, SYMBOL, "", "1");
        when(sockets.watched(DepthChannel.NAME)).thenReturn(Set.of(raw, grouped));
        when(depth.views(eq(Market.SPOT), eq(SYMBOL), any(), eq(true), anyInt()))
                .thenReturn(Optional.of(new DepthService.Views(
                        Map.of(ONE, view(101 * ONE, 5)), view(101 * ONE + 25_000_000L, 5))));

        publisher().publish();

        ArgumentCaptor<Subscription> subscriptions = ArgumentCaptor.captor();
        ArgumentCaptor<WsMessage<?>> frames = ArgumentCaptor.captor();
        verify(sockets, times(2)).broadcast(subscriptions.capture(), frames.capture());

        Map<Subscription, WsMessage<?>> sent = new java.util.HashMap<>();
        for (int i = 0; i < subscriptions.getAllValues().size(); i++) {
            sent.put(subscriptions.getAllValues().get(i), frames.getAllValues().get(i));
        }
        assertThat(bestBidOf(sent.get(raw))).isEqualTo("101.25");
        assertThat(bestBidOf(sent.get(grouped))).isEqualTo("101");
    }

    @Test
    void whenNobodyGroupsTheLadderIsNotRead() {
        when(sockets.watched(DepthChannel.NAME))
                .thenReturn(Set.of(Subscription.of(DepthChannel.NAME, SYMBOL)));
        when(depth.views(eq(Market.SPOT), eq(SYMBOL), eq(Set.of()), eq(true), anyInt()))
                .thenReturn(Optional.of(new DepthService.Views(Map.of(), view(101 * ONE, 5))));

        publisher().publish();

        ArgumentCaptor<java.util.Collection<Long>> groupings = ArgumentCaptor.captor();
        verify(depth).views(any(), anyString(), groupings.capture(), eq(true), anyInt());
        assertThat(groupings.getValue()).isEmpty();
    }

    @Test
    void anUnchangedBookIsNotResent() {
        when(sockets.watched(DepthChannel.NAME))
                .thenReturn(Set.of(Subscription.of(DepthChannel.NAME, SYMBOL)));
        when(depth.views(any(), anyString(), any(), anyBoolean(), anyInt()))
                .thenReturn(Optional.of(new DepthService.Views(Map.of(), view(101 * ONE, 5))));

        DepthPublisher publisher = publisher();
        publisher.publish();
        publisher.publish();

        verify(sockets, times(1)).broadcast(any(), any());
    }

    private static String bestBidOf(WsMessage<?> frame) {
        return ((DepthData) frame.data()).bids().get(0).price();
    }
}
