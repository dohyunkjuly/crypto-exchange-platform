package com.exchange.spot.settlement.testsupport;

import com.exchange.common.id.Ulid;
import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.contracts.spot.v1.OrderAccepted;
import java.util.Map;
import java.util.List;
import java.util.function.Supplier;
import java.util.UUID;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.Assumptions;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import java.time.Duration;
import java.util.Collection;
import java.util.Objects;
import org.springframework.context.ApplicationContext;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

public final class ConsumerReadiness {

    private ConsumerReadiness() {
    }

    public static void awaitAssignment(ApplicationContext ctx, Duration timeout)
            throws InterruptedException {
        KafkaListenerEndpointRegistry registry =
                ctx.getBean(KafkaListenerEndpointRegistry.class);
        long startedAt = System.currentTimeMillis();
        long deadline = startedAt + timeout.toMillis();

        while (System.currentTimeMillis() < deadline) {
            long assigned = registry.getListenerContainers().stream()
                    .map(container -> container.getAssignedPartitions())
                    .filter(Objects::nonNull)
                    .mapToLong(Collection::size)
                    .sum();
            if (assigned > 0) {
                System.out.printf("ASSIGNMENT_MS %d partitions=%d%n",
                        System.currentTimeMillis() - startedAt, assigned);
                Thread.sleep(500);
                return;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("settlement consumer never took any partition "
                + "within " + timeout + " -- it cannot have seen anything published after "
                + "this point");
    }

    public static void awaitLive(ApplicationContext ctx, String bootstrap, String group,
                                 String symbolCode, Duration timeout) throws Exception {
        awaitAssignment(ctx, timeout);
        long startedAt = System.currentTimeMillis();
        long deadline = startedAt + timeout.toMillis();

        Event marker = Event.newBuilder()
                .setSymbol(symbolCode)
                .setSequence(0)
                .setTimestampUs(System.currentTimeMillis() * 1_000)
                .setOrderAccepted(OrderAccepted.newBuilder()
                        .setOrderId(com.google.protobuf.ByteString.copyFrom(
                                Ulid.toBytes(UUID.randomUUID())))
                        .setUserId(0))
                .build();

        try (KafkaProducer<String, byte[]> producer = new KafkaProducer<>(Map.of(
                     ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
                     ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                     ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class));
             AdminClient admin = AdminClient.create(
                     Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap))) {
            int markers = 0;
            while (System.currentTimeMillis() < deadline) {
                RecordMetadata sent = producer.send(new ProducerRecord<>(
                        Topics.SPOT_EVENTS, symbolCode, marker.toByteArray())).get();
                markers++;
                TopicPartition tp = new TopicPartition(Topics.SPOT_EVENTS, sent.partition());

                long attemptDeadline = Math.min(deadline, System.currentTimeMillis() + 3_000);
                while (System.currentTimeMillis() < attemptDeadline) {
                    Map<TopicPartition, OffsetAndMetadata> committed = admin
                            .listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get();
                    OffsetAndMetadata c = committed.get(tp);
                    if (c != null && c.offset() > sent.offset()) {
                        System.out.printf("LIVE_MS %d markers=%d partition=%d%n",
                                System.currentTimeMillis() - startedAt, markers, sent.partition());
                        return;
                    }
                    Thread.sleep(200);
                }
            }
        }
        throw new IllegalStateException("settlement consumer never acknowledged a marker "
                + "within " + timeout + " -- it is assigned but not consuming, so nothing "
                + "published now would be delivered either");
    }

    public static void awaitSettledPast(String bootstrap, String group, TopicPartition tp,
                                        long offset, Duration timeout, Supplier<String> progress)
            throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        try (AdminClient admin = AdminClient.create(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap))) {
            while (System.currentTimeMillis() < deadline) {
                OffsetAndMetadata committed = admin.listConsumerGroupOffsets(group)
                        .partitionsToOffsetAndMetadata().get().get(tp);
                if (committed != null && committed.offset() > offset) {
                    return;
                }
                Thread.sleep(200);
            }
        }
        throw new AssertionError("settlement did not acknowledge offset " + offset + " within "
                + timeout + " -- progress at timeout: " + progress.get());
    }

    public static void abortIfSettlementAppIsRunning(String bootstrap) throws Exception {
        String appGroup = "spot-settlement";
        try (AdminClient admin = AdminClient.create(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap))) {
            ConsumerGroupDescription group = admin.describeConsumerGroups(List.of(appGroup))
                    .all().get().get(appGroup);
            if (group != null && !group.members().isEmpty()) {
                Assumptions.abort("spot-settlement is running and would settle this test's events "
                        + "too -- run `docker compose stop spot-settlement` first");
            }
        }
    }
}
