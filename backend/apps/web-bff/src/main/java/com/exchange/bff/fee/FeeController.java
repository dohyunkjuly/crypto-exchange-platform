package com.exchange.bff.fee;

import com.exchange.bff.common.security.CurrentUser;
import com.exchange.bff.fee.dto.FeeRatesView;
import com.exchange.fee.FeeProduct;
import com.exchange.fee.FeeQueryService;
import com.exchange.user.identity.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/bff/fees")
public class FeeController {

    private final FeeQueryService fees;

    public FeeController(FeeQueryService fees) {
        this.fees = fees;
    }

    @GetMapping
    public FeeRatesView fees(@CurrentUser User user) {
        return FeeRatesView.of(fees.summaryFor(user.getId(), user.getParentUserId(), FeeProduct.SPOT));
    }
}
