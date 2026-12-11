package com.exchange.admin.bff;

import com.exchange.admin.bff.cli.CreateAdmin;
import java.io.IOException;
import java.util.Arrays;
import com.exchange.copy.leader.CopyLeaderService;
import com.exchange.fee.FeeQueryService;
import com.exchange.fee.tier.FeeTierService;
import com.exchange.spot.symbol.MarketListingService;
import com.exchange.user.apikey.ApiKeyRevocationService;
import com.exchange.user.kyc.KycService;
import com.exchange.user.subaccount.SubAccountService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration;
import org.springframework.boot.autoconfigure.data.mongo.MongoRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"com.exchange.admin", "com.exchange.core.api",
        "com.exchange.wallet"},
        exclude = {MongoAutoConfiguration.class, MongoDataAutoConfiguration.class,
                MongoRepositoriesAutoConfiguration.class})
@EntityScan("com.exchange")
@EnableJpaRepositories("com.exchange")
@Import({ApiKeyRevocationService.class, KycService.class, MarketListingService.class, FeeTierService.class,
        FeeQueryService.class,
        CopyLeaderService.class, SubAccountService.class})
public class AdminBffApplication {

    public static void main(String[] args) throws IOException {
        if (args.length > 0 && args[0].equals("create-admin")) {
            CreateAdmin.run(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        SpringApplication.run(AdminBffApplication.class, args);
    }
}
