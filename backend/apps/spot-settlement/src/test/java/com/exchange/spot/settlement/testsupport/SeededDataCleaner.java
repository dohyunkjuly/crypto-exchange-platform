package com.exchange.spot.settlement.testsupport;

import com.exchange.spot.symbol.SpotSymbol;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

public final class SeededDataCleaner {

    private SeededDataCleaner() {
    }

    public static void purge(ApplicationContext ctx, SpotSymbol symbol) {
        if (symbol == null || symbol.getId() == null) {
            return;
        }
        purge(ctx.getBean(JdbcTemplate.class), symbol.getId(),
                symbol.getBaseAssetId(), symbol.getQuoteAssetId());
    }

    public static void purge(JdbcTemplate jdbc, Long symbolId, Long baseAssetId,
                             Long quoteAssetId) {
        jdbc.update("""
                DELETE f FROM spot_order_fill_log f
                    JOIN spot_orders o ON o.id = f.order_id
                 WHERE o.symbol_id = ?
                """, symbolId);
        jdbc.update("DELETE FROM spot_orders WHERE symbol_id = ?", symbolId);
        jdbc.update("DELETE FROM spot_trades WHERE symbol_id = ?", symbolId);

        jdbc.update("DELETE FROM wallet_ledger_entries WHERE asset_id IN (?, ?)",
                baseAssetId, quoteAssetId);
        jdbc.update("DELETE FROM wallet_balances WHERE asset_id IN (?, ?)",
                baseAssetId, quoteAssetId);

        jdbc.update("DELETE FROM spot_symbols WHERE id = ?", symbolId);
        jdbc.update("DELETE FROM wallet_assets WHERE id IN (?, ?)", baseAssetId, quoteAssetId);
    }
}
