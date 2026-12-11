package com.exchange.wallet.asset;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AssetNames {

    private static final Logger log = LoggerFactory.getLogger(AssetNames.class);

    private final AssetRepository assets;

    private volatile Map<Long, String> byId = Map.of();

    public AssetNames(AssetRepository assets) {
        this.assets = assets;
        refresh();
    }

    public Optional<String> of(long assetId) {
        return Optional.ofNullable(byId.get(assetId));
    }

    @Scheduled(fixedDelayString = "${exchange.wallet.asset-refresh-ms:60000}")
    public final void refresh() {
        try {
            byId = assets.findAll().stream()
                    .collect(Collectors.toUnmodifiableMap(Asset::getId, Asset::getSymbol));
        } catch (RuntimeException e) {
            log.warn("could not refresh asset names; serving the previous map", e);
        }
    }
}
