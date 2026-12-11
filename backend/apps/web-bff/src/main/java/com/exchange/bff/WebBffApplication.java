package com.exchange.bff;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(
        scanBasePackages = {"com.exchange.bff", "com.exchange.core", "com.exchange.user",
                "com.exchange.wallet", "com.exchange.spot", "com.exchange.marketdata",
                "com.exchange.fee",
                // The order path's hook for lead and copy accounts: unscanned, their orders go unchecked.
                "com.exchange.copy"})
@EntityScan("com.exchange")
@EnableJpaRepositories("com.exchange")
public class WebBffApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebBffApplication.class, args);
    }
}
