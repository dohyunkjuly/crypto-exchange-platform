package com.exchange.admin.bff.treasury.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import com.exchange.common.money.Money;
import com.exchange.wallet.treasury.TreasuryQueryService.AssetHoldings;
import com.exchange.wallet.treasury.TreasuryQueryService.FeeFlow;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record TreasuryView(List<AssetLine> assets, Instant sweptAt) {

    public record MoveFees(@NotNull UUID id,
                           @NotBlank String asset,
                           @NotBlank String amount,
                           @NotBlank @Size(max = 255) String reason) {
    }

    public record PayOut(@NotNull UUID id,
                         @NotBlank String customer,
                         @NotBlank String asset,
                         @NotBlank String amount,
                         @NotBlank @Size(max = 255) String reason) {
    }

    public record Move(Instant at, String kind, String admin, String asset, String amount, String to, String reason) {
    }

    public record AssetLine(String symbol, String name, int displayDecimals,
                            String customerAvailable, String customerLocked, String customerTotal,
                            long holders, String feeAccount, String treasuryAccount,
                            Map<String, Flow> periods) {
    }

    public record Flow(String fees, String rebates, String net) {

        public static Flow of(FeeFlow flow) {
            return new Flow(Money.toDecimal(flow.fees()), Money.toDecimal(flow.rebates()),
                    Money.toDecimal(flow.net()));
        }

        public static Flow zero() {
            return new Flow("0", "0", "0");
        }
    }

    public static AssetLine line(AssetHoldings h, Map<String, Flow> periods) {
        return new AssetLine(h.symbol(), h.name(), h.displayDecimals(),
                Money.toDecimal(h.customerAvailable()), Money.toDecimal(h.customerLocked()),
                Money.toDecimal(h.customerTotal()), h.holders(),
                Money.toDecimal(h.feeAccount()), Money.toDecimal(h.treasuryAccount()), periods);
    }
}
