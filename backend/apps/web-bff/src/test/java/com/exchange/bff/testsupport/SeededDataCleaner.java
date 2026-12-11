package com.exchange.bff.testsupport;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

public class SeededDataCleaner {

    private final JdbcTemplate jdbc;

    public SeededDataCleaner(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void purgeMarket(Long symbolId, Long baseAssetId, Long quoteAssetId) {
        if (symbolId == null) {
            return;
        }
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

    public void purgeUsers(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        List<Long> all = new ArrayList<>(userIds);
        all.addAll(0, jdbc.queryForList("SELECT id FROM user_users WHERE parent_user_id IN ("
                + placeholders(userIds.size()) + ")", Long.class, userIds.toArray()));
        String ids = placeholders(all.size());
        Object[] args = all.toArray();
        for (String table : List.of("user_sessions", "user_auth_events", "user_api_keys",
                "user_mfa_methods", "user_mfa_recovery_codes", "user_kyc_profiles",
                "user_email_verification_tokens", "fee_user_overrides",
                "wallet_balances", "wallet_ledger_entries")) {
            jdbc.update("DELETE FROM " + table + " WHERE user_id IN (" + ids + ")", args);
        }
        jdbc.update("DELETE FROM wallet_transfers WHERE from_user_id IN (" + ids + ") OR to_user_id IN ("
                + ids + ")", concat(args, args));
        jdbc.update("DELETE FROM user_users WHERE id IN (" + ids + ") AND parent_user_id IS NOT NULL", args);
        jdbc.update("DELETE FROM user_users WHERE id IN (" + ids + ")", args);
    }

    private static Object[] concat(Object[] a, Object[] b) {
        Object[] both = new Object[a.length + b.length];
        System.arraycopy(a, 0, both, 0, a.length);
        System.arraycopy(b, 0, both, a.length, b.length);
        return both;
    }

    private static String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }
}
