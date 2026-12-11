package com.exchange.copy.settings;

import com.exchange.wallet.asset.AssetService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CopyQuoteAsset {

    private final AssetService assets;
    private final String symbol;
    private volatile Long id;

    public CopyQuoteAsset(AssetService assets, @Value("${exchange.copy.quote-asset}") String symbol) {
        this.assets = assets;
        this.symbol = symbol;
    }

    public String symbol() {
        return symbol;
    }

    public Long id() {
        Long resolved = id;
        if (resolved == null) {
            resolved = assets.getBySymbol(symbol).getId();
            id = resolved;
        }
        return resolved;
    }
}
