package com.exchange.bff.dev;

import com.exchange.bff.wallet.dto.BalanceView;
import com.exchange.common.money.Money;
import com.exchange.core.api.error.CommonErrorCode;
import com.exchange.core.api.exception.ApiException;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetService;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.ledger.ReferenceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/dev")
@Profile("dev")
public class DevFundingController {

    private static final Logger log = LoggerFactory.getLogger(DevFundingController.class);

    static final long MAX_PER_CALL = Money.toWire("10000000");

    private final BalanceService balances;
    private final AssetService assets;
    private final UserRepository users;

    public DevFundingController(BalanceService balances, AssetService assets, UserRepository users) {
        this.balances = balances;
        this.assets = assets;
        this.users = users;
    }

    @PostMapping("/fund")
    public BalanceView fund(@Valid @RequestBody FundRequest request) {
        User user = users.findByEmail(request.email())
                .orElseThrow(() -> new ApiException(CommonErrorCode.VALIDATION_FAILED));
        Asset asset = assets.getBySymbol(request.asset());
        long amount = parseAmount(request.amount());

        log.warn("DEV PROFILE -- crediting {} {} to user {} with no deposit behind it. "
                + "This must never run in production.", request.amount(), asset.getSymbol(), user.getId());
        Balance credited = balances.deposit(user.getId(), asset.getId(), amount, ReferenceType.ADMIN,
                "dev-faucet", "dev-faucet:" + user.getId() + ":" + asset.getSymbol() + ":" + request.reference());
        return BalanceView.of(credited, asset);
    }

    private static long parseAmount(String amount) {
        long scaled;
        try {
            scaled = Money.toWire(amount);
        } catch (ArithmeticException | IllegalArgumentException e) {
            throw new ApiException(CommonErrorCode.VALIDATION_FAILED);
        }
        if (scaled <= 0 || scaled > MAX_PER_CALL) {
            throw new ApiException(CommonErrorCode.VALIDATION_FAILED);
        }
        return scaled;
    }

    public record FundRequest(@NotBlank String email, @NotBlank String asset,
                              @NotBlank String amount, @NotBlank String reference) {}
}
