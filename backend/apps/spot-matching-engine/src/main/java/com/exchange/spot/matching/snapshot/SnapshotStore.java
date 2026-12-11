package com.exchange.spot.matching.snapshot;

import com.exchange.contracts.spot.v1.BookSnapshot;
import com.exchange.contracts.spot.v1.SnapshotPointer;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Component
public class SnapshotStore {

    private static final Logger log = LoggerFactory.getLogger(SnapshotStore.class);

    public static final String TOPIC = "exchange.spot.snapshot-pointers.v1";

    private final KafkaTemplate<String, byte[]> kafka;
    private final String bootstrapServers;
    private final S3Client s3;
    private final String bucket;
    private final String endpoint;

    private final boolean required;    

    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "snapshot-writer");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<Integer, BookSnapshot> pending = new ConcurrentHashMap<>();

    private final Map<Integer, String> currentKey = new java.util.HashMap<>();

    public SnapshotStore(KafkaTemplate<String, byte[]> kafka,
                         @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers,
                         @Value("${engine.snapshot-storage.bucket}") String bucket,
                         @Value("${engine.snapshot-storage.region}") String region,
                         @Value("${engine.snapshot-storage.endpoint:}") String endpoint,
                         @Value("${engine.snapshot-storage.access-key:}") String accessKey,
                         @Value("${engine.snapshot-storage.secret-key:}") String secretKey,
                         @Value("${engine.snapshot-storage.required:true}") boolean required) {
        this.kafka = kafka;
        this.bootstrapServers = bootstrapServers;
        this.bucket = bucket;
        this.endpoint = endpoint;
        this.required = required;
        this.s3 = buildClient(region, endpoint, accessKey, secretKey);
    }

    private static S3Client buildClient(String region, String endpoint,
                                        String accessKey, String secretKey) {
        var builder = S3Client.builder().region(Region.of(region));

        builder.credentialsProvider(accessKey.isBlank()
                ? DefaultCredentialsProvider.create()
                : StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)));

        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
            builder.serviceConfiguration(
                    S3Configuration.builder().pathStyleAccessEnabled(true).build());
        }
        return builder.build();
    }

    @PostConstruct
    void ensureBucket() {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            return;
        } catch (S3Exception e) {
            if (e.statusCode() != 404) {
                unreachable(e);
                return;
            }
        } catch (Exception e) {
            unreachable(e);
            return;
        }
        try {
            s3.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("created snapshot bucket {}", bucket);
        } catch (Exception e) {
            unreachable(e);
        }
    }

    private void unreachable(Exception cause) {
        String where = endpoint.isBlank() ? "AWS S3 (no endpoint override)" : endpoint;
        if (!required) {
            log.warn("snapshot storage {} at {} is unreachable, and snapshots are configured "
                            + "as optional; the engine will match orders but save nothing, "
                            + "so every restart replays the whole command log",
                    bucket, where, cause);
            return;
        }
        throw new IllegalStateException(
                "snapshot storage is unreachable at startup: bucket=" + bucket
                        + " endpoint=" + where + ". Refused to start rather than just warning, "
                        + "because this is almost always a config mistake, and one that "
                        + "wouldn't be visible: the engine would run, match correctly, save no "
                        + "snapshots, and look healthy right up until a restart had to replay "
                        + "the whole log. Check SNAPSHOT_BUCKET, SNAPSHOT_S3_ENDPOINT (leave "
                        + "empty for real S3), and the credentials. To start without snapshots "
                        + "on purpose, set engine.snapshot-storage.required=false.", cause);
    }

    public void write(BookSnapshot snapshot) {
        pending.put(snapshot.getPartition(), snapshot);
        writer.execute(() -> drain(snapshot.getPartition()));
    }

    private void drain(int partition) {
        BookSnapshot snapshot = pending.remove(partition);
        if (snapshot == null) {
            return;
        }
        String key = keyFor(partition, snapshot.getOffset());
        try {
            // Read before the new pointer is published: afterwards the latest record is this snapshot itself.
            String previousKey = previousKeyFor(partition);

            byte[] body = snapshot.toByteArray();
            s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key).build(),
                    RequestBody.fromBytes(body));

            // Object first: a pointer published before its object is durable names a snapshot nobody can read.
            SnapshotPointer pointer = SnapshotPointer.newBuilder()
                    .setPartition(partition)
                    .setOffset(snapshot.getOffset())
                    .setTimestampUs(snapshot.getTimestampUs())
                    .setKey(key)
                    .setSizeBytes(body.length)
                    .build();
            kafka.send(new ProducerRecord<>(TOPIC, partition,
                    String.valueOf(partition), pointer.toByteArray())).get();

            log.info("snapshot written for partition {} at offset {} ({} symbols, {} bytes, {})",
                    partition, snapshot.getOffset(), snapshot.getSymbolsCount(),
                    body.length, key);

            currentKey.put(partition, key);
            deleteSuperseded(partition, previousKey, key);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("interrupted writing a snapshot for partition {}", partition, e);
        } catch (Exception e) {
            log.warn("could not write snapshot for partition {} to {}", partition, key, e);
        }
    }

    private String previousKeyFor(int partition) {
        if (currentKey.containsKey(partition)) {
            return currentKey.get(partition);
        }
        return latestPointer(partition).map(SnapshotPointer::getKey).orElse(null);
    }

    private void deleteSuperseded(int partition, String previousKey, String justWrittenKey) {
        if (previousKey == null || previousKey.equals(justWrittenKey)) {
            return;
        }
        try {
            s3.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket).key(previousKey).build());
            log.info("removed superseded snapshot {} for partition {}", previousKey, partition);
        } catch (Exception e) {
            log.warn("could not remove superseded snapshot {} for partition {}",
                    previousKey, partition, e);
        }
    }

    @PreDestroy
    void flush() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                log.warn("snapshot writer still busy at shutdown; "
                        + "the last snapshot may not have landed");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public Optional<BookSnapshot> latestFor(int partition) {
        Optional<SnapshotPointer> pointer = latestPointer(partition);
        if (pointer.isEmpty()) {
            return Optional.empty();
        }
        SnapshotPointer found = pointer.get();
        try {
            byte[] body = s3.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(bucket).key(found.getKey()).build()).asByteArray();

            if (body.length != found.getSizeBytes()) {
                // A short read that still parses would restore a partial book: worse than a full replay.
                log.warn("snapshot {} is {} bytes, pointer says {}; replaying instead",
                        found.getKey(), body.length, found.getSizeBytes());
                return Optional.empty();
            }
            return Optional.of(BookSnapshot.parseFrom(body));

        } catch (Exception e) {
            log.warn("could not read snapshot {} for partition {}; replaying from the start",
                    found.getKey(), partition, e);
            return Optional.empty();
        }
    }

    private Optional<SnapshotPointer> latestPointer(int partition) {
        TopicPartition topicPartition = new TopicPartition(TOPIC, partition);
        try (KafkaConsumer<String, byte[]> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ConsumerConfig.GROUP_ID_CONFIG, "snapshot-reader-" + UUID.randomUUID(),
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class,
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false",
                ConsumerConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, "10000"))) {

            consumer.assign(List.of(topicPartition));
            long end = consumer.endOffsets(List.of(topicPartition)).get(topicPartition);
            long start = consumer.beginningOffsets(List.of(topicPartition)).get(topicPartition);
            if (end <= start) {
                return Optional.empty();
            }

            consumer.seek(topicPartition, end - 1);
            ConsumerRecords<String, byte[]> records = consumer.poll(Duration.ofSeconds(10));
            SnapshotPointer newest = null;
            for (ConsumerRecord<String, byte[]> record : records) {
                newest = SnapshotPointer.parseFrom(record.value());
            }
            return Optional.ofNullable(newest);

        } catch (Exception e) {
            log.warn("could not read a snapshot pointer for partition {}; "
                    + "replaying from the start", partition, e);
            return Optional.empty();
        }
    }

    static String keyFor(int partition, long offset) {
        return String.format("partition=%d/offset=%019d.pb", partition, offset);
    }
}
