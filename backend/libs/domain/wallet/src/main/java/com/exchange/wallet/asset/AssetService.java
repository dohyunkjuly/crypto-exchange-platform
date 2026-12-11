package com.exchange.wallet.asset;

import com.exchange.wallet.asset.exception.AssetExceptions.AssetNotFoundException;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AssetService {

    private final AssetRepository assets;

    public AssetService(AssetRepository assets) {
        this.assets = assets;
    }

    public List<Asset> listTradable() {
        return assets.findByTradingEnabledTrue();
    }

    public List<Asset> listByIds(Collection<Long> ids) {
        return assets.findAllById(ids);
    }

    public Asset getById(Long id) {
        return assets.findById(id).orElseThrow(() -> new AssetNotFoundException(id));
    }

    public Asset getBySymbol(String symbol) {
        return assets.findBySymbol(symbol).orElseThrow(() -> new AssetNotFoundException(symbol));
    }
}
