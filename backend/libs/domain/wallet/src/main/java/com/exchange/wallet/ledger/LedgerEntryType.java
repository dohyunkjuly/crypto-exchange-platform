package com.exchange.wallet.ledger;

/** Never rename or remove one: the name is on disk. */
public enum LedgerEntryType {
    DEPOSIT,
    WITHDRAWAL,
    ORDER_LOCK,
    ORDER_UNLOCK,
    TRADE_CREDIT,
    TRADE_DEBIT,
    FEE,
    REBATE,
    TRANSFER_IN,
    TRANSFER_OUT,
    ADJUSTMENT,
    FEE_SWEEP,
    PROFIT_SHARE_OUT,
    PROFIT_SHARE_IN
}
