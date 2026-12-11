package com.exchange.marketdata.testsupport;

import com.exchange.common.kafka.Topics;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.errors.TopicExistsException;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;

public final class EventsTopic {

    public static final int PARTITIONS = 8;

    private EventsTopic() {
    }

    public static void ensureExists(String bootstrapServers) {
        try (AdminClient admin = AdminClient.create(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers))) {
            admin.createTopics(List.of(new NewTopic(Topics.SPOT_EVENTS, PARTITIONS, (short) 1)))
                    .all().get();
        } catch (ExecutionException e) {
            if (!(e.getCause() instanceof TopicExistsException)) {
                throw new IllegalStateException("could not create " + Topics.SPOT_EVENTS, e);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted creating " + Topics.SPOT_EVENTS, e);
        }
    }

    public static void awaitAssignment(ConfigurableApplicationContext ctx, Duration timeout)
            throws InterruptedException {
        KafkaListenerEndpointRegistry registry =
                ctx.getBean(KafkaListenerEndpointRegistry.class);
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        long assigned = 0;
        while (System.currentTimeMillis() < deadline) {
            assigned = registry.getListenerContainers().stream()
                    .map(container -> container.getAssignedPartitions())
                    .filter(Objects::nonNull)
                    .mapToLong(java.util.Collection::size)
                    .sum();
            if (assigned == PARTITIONS) {
                Thread.sleep(500);
                return;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("consumer never took all " + PARTITIONS
                + " partitions of " + Topics.SPOT_EVENTS + " (got " + assigned + ")");
    }
}
