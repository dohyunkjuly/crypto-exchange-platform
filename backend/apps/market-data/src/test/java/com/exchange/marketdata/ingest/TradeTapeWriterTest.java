package com.exchange.marketdata.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.ingest.TradeTapeWriter.TapeEntry;
import com.exchange.marketdata.tape.PublicTrade;
import com.exchange.marketdata.tape.TradeTape;
import java.time.Instant;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

@ExtendWith(MockitoExtension.class)
class TradeTapeWriterTest {

    private static final String COLLECTION = "spot_market_trades";
    private static final long ONE = 100_000_000L;

    @Mock
    private MongoTemplate mongo;

    private TradeTapeWriter writer;

    @BeforeEach
    void setUp() {
        writer = new TradeTapeWriter(mongo);
    }

    @Test
    void oneWritePerSymbolNotPerTrade() {
        writer.apply(List.of(
                entry("BTCUSDT", 1), entry("BTCUSDT", 2), entry("BTCUSDT", 3),
                entry("ETHUSDT", 1), entry("ETHUSDT", 2)));

        verify(mongo, times(2))
                .upsert(any(Query.class), any(Update.class), eq(TradeTape.class), anyString());
    }

    @Test
    void thePushKeepsOnlyTheNewestTradesAndCapsInTheSameUpdate() {
        writer.apply(List.of(entry("BTCUSDT", 1), entry("BTCUSDT", 2)));

        String rendered = captureUpdateObject().toString();
        assertThat(rendered).contains("$push").contains("trades");
        assertThat(rendered).contains("$slice").contains(String.valueOf(-TradeTape.CAPACITY));
    }

    @Test
    void everyWriteIsGuardedByTheWatermark() {
        writer.apply(List.of(entry("BTCUSDT", 7), entry("BTCUSDT", 9)));

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).upsert(query.capture(), any(Update.class), eq(TradeTape.class),
                eq(COLLECTION));
        String json = query.getValue().getQueryObject().toJson();
        assertThat(json).contains("lastSequence").contains("$lt").contains("$or");

        assertThat(captureUpdate().get("$set", Document.class).get("lastSequence"))
                .isEqualTo(9L);
    }

    @Test
    void writesNothingForAnEmptyBatch() {
        writer.apply(List.of());

        verify(mongo, never())
                .upsert(any(Query.class), any(Update.class), eq(TradeTape.class), anyString());
    }

    @Test
    void aDuplicateKeyIsAnAlreadyAppliedBatchNotAnError() {
        when(mongo.upsert(any(Query.class), any(Update.class), eq(TradeTape.class), anyString()))
                .thenThrow(new DuplicateKeyException("E11000"));

        writer.apply(List.of(entry("BTCUSDT", 7)));

        verify(mongo, times(1)).upsert(any(Query.class), any(Update.class), eq(TradeTape.class), anyString());
    }

    @Test
    void aBatchStartingAtSequenceOneReplacesAnOldTape() {
        when(mongo.upsert(any(Query.class), any(Update.class), eq(TradeTape.class), anyString()))
                .thenThrow(new DuplicateKeyException("E11000")).thenReturn(null);

        writer.apply(List.of(entry("BTCUSDT", 1), entry("BTCUSDT", 2)));

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo, times(2)).upsert(query.capture(), any(Update.class), eq(TradeTape.class), anyString());
        assertThat(query.getAllValues().get(1).getQueryObject().toJson()).doesNotContain("lastSequence");
    }

    private Document captureUpdate() {
        return (Document) captured().getUpdateObject();
    }

    private Update captureUpdateObject() {
        return captured();
    }

    private Update captured() {
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).upsert(any(Query.class), update.capture(), eq(TradeTape.class),
                eq(COLLECTION));
        return update.getValue();
    }

    private static TapeEntry entry(String symbol, long sequence) {
        return new TapeEntry(Market.SPOT, symbol, new PublicTrade(
                sequence, 100 * ONE, ONE, 100 * ONE, "BUY",
                Instant.EPOCH.plusSeconds(sequence)));
    }
}
