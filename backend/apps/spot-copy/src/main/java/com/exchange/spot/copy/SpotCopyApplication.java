package com.exchange.spot.copy;

import com.exchange.fee.FeeQueryService;
import com.exchange.spot.order.OrderService;
import com.exchange.spot.outbox.CommandOutboxPublisher;
import com.exchange.spot.outbox.CommandOutboxService;
import com.exchange.spot.outbox.CommandOutboxSweeper;
import com.exchange.spot.symbol.CommandPartitions;
import com.exchange.spot.symbol.EnginePresence;
import com.exchange.spot.symbol.EnginePresenceConsumerConfig;
import com.exchange.spot.symbol.EnginePresenceConsumerGroup;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.user.subaccount.SubAccountService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration;
import org.springframework.boot.autoconfigure.data.mongo.MongoRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(
        scanBasePackages = {"com.exchange.spot.copy", "com.exchange.copy", "com.exchange.core",
                "com.exchange.wallet"},
        exclude = {MongoAutoConfiguration.class, MongoDataAutoConfiguration.class,
                MongoRepositoriesAutoConfiguration.class})
@EntityScan("com.exchange")
@EnableJpaRepositories("com.exchange")
@Import({OrderService.class, CommandOutboxService.class, CommandOutboxPublisher.class, CommandOutboxSweeper.class,
        CommandPartitions.class, FeeQueryService.class, EligibilityService.class,
        EnginePresence.class, EnginePresenceConsumerGroup.class, EnginePresenceConsumerConfig.class,
        SubAccountService.class})
@EnableScheduling
public class SpotCopyApplication {

    public static void main(String[] args) {
        SpringApplication.run(SpotCopyApplication.class, args);
    }
}
