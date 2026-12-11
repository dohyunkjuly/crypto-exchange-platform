package com.exchange.bff.dev;

import com.exchange.common.crypto.Totp;
import com.exchange.common.money.Money;
import com.exchange.core.api.error.CommonErrorCode;
import com.exchange.core.api.exception.ApiException;
import com.exchange.fee.FeeProduct;
import com.exchange.fee.override.UserFeeOverride;
import com.exchange.fee.override.UserFeeOverrideRepository;
import com.exchange.user.apikey.ApiKeyService;
import com.exchange.user.apikey.dto.CreatedApiKey;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.kyc.KycLevel;
import com.exchange.user.kyc.KycService;
import com.exchange.user.mfa.MfaService;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetService;
import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.ledger.ReferenceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/dev")
@Profile("dev")
public class DevAccountsController {

    private static final Logger log = LoggerFactory.getLogger(DevAccountsController.class);

    private static final int MAX_BATCH = 500;

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final KycService kyc;
    private final MfaService mfa;
    private final ApiKeyService apiKeys;
    private final BalanceService balances;
    private final AssetService assets;
    private final UserFeeOverrideRepository feeOverrides;
    private final String issuer;

    public DevAccountsController(UserRepository users, PasswordEncoder passwords, KycService kyc,
                                 MfaService mfa, ApiKeyService apiKeys, BalanceService balances,
                                 AssetService assets, UserFeeOverrideRepository feeOverrides,
                                 @Value("${EXCHANGE_NAME}") String exchangeName) {
        this.issuer = exchangeName.trim();
        this.users = users;
        this.passwords = passwords;
        this.kyc = kyc;
        this.mfa = mfa;
        this.apiKeys = apiKeys;
        this.balances = balances;
        this.assets = assets;
        this.feeOverrides = feeOverrides;
    }

    @PostMapping("/accounts")
    public DevAccounts create(@Valid @RequestBody CreateAccountsRequest request) {
        long fund = fundingAmount(request.fund());
        List<Asset> tradable = assets.listTradable();
        String hash = passwords.encode(DevSeeder.PASSWORD);
        String run = UUID.randomUUID().toString().substring(0, 8);

        List<DevAccount> created = new ArrayList<>(request.count());
        for (int i = 1; i <= request.count(); i++) {
            created.add(create("%s-%s-%03d@example.com".formatted(request.label(), run, i), hash, tradable, fund));
        }
        log.warn("DEV PROFILE -- created {} accounts, each verified, KYC {}, 2FA on, keyed, fee-free "
                + "and funded with {} of every asset. This must never run in production.",
                created.size(), KycLevel.INTERMEDIATE, request.fund());
        return new DevAccounts(DevSeeder.PASSWORD, created);
    }

    private DevAccount create(String email, String passwordHash, List<Asset> tradable, long fund) {
        User user = new User(email, passwordHash);
        user.setName(email.substring(0, email.indexOf('@')));
        user.setEmailVerified(true);
        Long id = users.save(user).getId();

        kyc.approve(id, KycLevel.INTERMEDIATE, null);
        String secret = mfa.startTotpEnrolment(id, email, issuer).secret();
        mfa.confirmTotpEnrolment(id, Totp.codeAt(secret, Instant.now()), "127.0.0.1");

        for (Asset asset : tradable) {
            balances.deposit(id, asset.getId(), fund, ReferenceType.ADMIN, "dev-accounts",
                    "dev-accounts:" + id + ":" + asset.getSymbol());
        }
        UserFeeOverride free = new UserFeeOverride(id, FeeProduct.SPOT, 0, 0);
        free.setReason("dev-accounts");
        feeOverrides.save(free);

        CreatedApiKey key = apiKeys.create(id, "bot", true, true, false, List.of(), null,
                Totp.codeAt(secret, Instant.now().plusSeconds(30)), "127.0.0.1");
        return new DevAccount(email, id, key.key().getApiKey(), key.secret(), secret);
    }

    private static long fundingAmount(String fund) {
        long scaled;
        try {
            scaled = Money.toWire(fund);
        } catch (ArithmeticException | IllegalArgumentException e) {
            throw new ApiException(CommonErrorCode.VALIDATION_FAILED);
        }
        if (scaled <= 0 || scaled > DevFundingController.MAX_PER_CALL) {
            throw new ApiException(CommonErrorCode.VALIDATION_FAILED);
        }
        return scaled;
    }

    public record CreateAccountsRequest(@Min(1) @Max(MAX_BATCH) int count,
                                        @NotBlank @Size(max = 32) String label,
                                        @NotBlank String fund) {}

    public record DevAccount(String email, Long userId, String apiKey, String apiSecret, String totpSecret) {}

    public record DevAccounts(String password, List<DevAccount> accounts) {}
}
