package com.exchange.spot.openapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"com.exchange.spot.openapi", "com.exchange.core",
        "com.exchange.user", "com.exchange.wallet", "com.exchange.fee", "com.exchange.spot",
        // The order path's hook for lead and copy accounts: unscanned, their orders go unchecked.
        "com.exchange.marketdata", "com.exchange.copy"})
@EnableScheduling
@EntityScan("com.exchange")
@EnableJpaRepositories("com.exchange")
public class OpenApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpenApiApplication.class, args);
    }
}
