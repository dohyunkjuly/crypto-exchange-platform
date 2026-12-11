package com.exchange.wallet.balance;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Settlement;
import com.google.protobuf.InvalidProtocolBufferException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class BalanceChangePublisherTest {

    private static final Long USER_ID = 7L;
    private static final Long ASSET_ID = 2L;

    @Mock
    private KafkaTemplate<String, byte[]> kafka;

    private BalanceChangePublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new BalanceChangePublisher(kafka);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        publisher.shutdown();
    }

    @Test
    void nothingIsSentBeforeTheTransactionCommits() {
        publisher.publishAfterCommit(balance(1_000L, 0L, 4L));

        verify(kafka, never()).send(anyString(), anyString(), any());
    }

    @Test
    void arollbackSendsNothing() {
        publisher.publishAfterCommit(balance(1_000L, 0L, 4L));

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(kafka, never()).send(anyString(), anyString(), any());
    }

    @Test
    void thebalanceIsSentOnceTheTransactionCommits() throws Exception {
        publisher.publishAfterCommit(balance(600L, 400L, 4L));

        commit();

        Settlement sent = captureSent();
        assertSettlement(sent, 600L, 400L, 4L);
    }

    @Test
    void valuesAreReadAtCommitTimeNotAtRegistration() throws Exception {
        Balance balance = balance(1_000L, 0L, 4L);
        publisher.publishAfterCommit(balance);

        ReflectionTestUtils.setField(balance, "version", 5L);
        balance.lock(250L);

        commit();

        Settlement sent = captureSent();
        assertSettlement(sent, 750L, 250L, 5L);
    }

    @Test
    void messagesAreKeyedByUserId() {
        publisher.publishAfterCommit(balance(1_000L, 0L, 4L));

        commit();

        verify(kafka, timeout(2_000))
                .send(eq(Topics.SPOT_SETTLEMENTS), eq(USER_ID.toString()), any());
    }

    @Test
    void asendFailureIsSwallowed() {
        when(kafka.send(anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("broker is down"));

        publisher.publishAfterCommit(balance(1_000L, 0L, 4L));

        assertThatCode(this::commit).doesNotThrowAnyException();
        verify(kafka, timeout(2_000)).send(anyString(), anyString(), any());
    }

    @Test
    void withoutATransactionNothingIsRegisteredOrSent() {
        TransactionSynchronizationManager.clearSynchronization();

        publisher.publishAfterCommit(balance(1_000L, 0L, 4L));

        verify(kafka, never()).send(anyString(), anyString(), any());
    }

    private void commit() {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
    }

    private Settlement captureSent() throws InvalidProtocolBufferException {
        ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
        verify(kafka, timeout(2_000)).send(eq(Topics.SPOT_SETTLEMENTS), anyString(),
                payload.capture());
        return Settlement.parseFrom(payload.getValue());
    }

    private static void assertSettlement(Settlement sent, long free, long locked, long version) {
        org.assertj.core.api.Assertions.assertThat(sent.getUserId()).isEqualTo(USER_ID);
        org.assertj.core.api.Assertions.assertThat(sent.hasBalanceChanged()).isTrue();
        org.assertj.core.api.Assertions.assertThat(sent.getBalanceChanged().getAssetId())
                .isEqualTo(ASSET_ID);
        org.assertj.core.api.Assertions.assertThat(sent.getBalanceChanged().getFree())
                .isEqualTo(free);
        org.assertj.core.api.Assertions.assertThat(sent.getBalanceChanged().getLocked())
                .isEqualTo(locked);
        org.assertj.core.api.Assertions.assertThat(sent.getBalanceChanged().getVersion())
                .isEqualTo(version);
    }

    private static Balance balance(long available, long locked, long version) {
        Balance balance = new Balance(USER_ID, ASSET_ID);
        balance.credit(available + locked);
        if (locked > 0) {
            balance.lock(locked);
        }
        ReflectionTestUtils.setField(balance, "version", version);
        return balance;
    }
}
