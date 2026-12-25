package com.exchange.wallet.balance;

import com.exchange.wallet.ledger.LedgerEntry;
import com.exchange.wallet.ledger.LedgerEntryRepository;
import com.exchange.wallet.ledger.LedgerEntryType;
import com.exchange.wallet.ledger.ReferenceType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ObjLongConsumer;
import java.util.function.ToLongFunction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BalanceService {

    private final BalanceRepository balances;
    private final LedgerEntryRepository ledgerEntries;
    private final BalanceChangePublisher changes;

    public BalanceService(BalanceRepository balances, LedgerEntryRepository ledgerEntries,
                          BalanceChangePublisher changes) {
        this.balances = balances;
        this.ledgerEntries = ledgerEntries;
        this.changes = changes;
    }

    public List<Balance> list(Long userId) {
        return balances.findByUserId(userId);
    }

    public List<Balance> list(Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : balances.findByUserIdIn(userIds);
    }

    @Transactional
    public Balance lock(Long userId, Long assetId, long amount,
                        ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.LOCK, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance unlock(Long userId, Long assetId, long amount,
                          ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.UNLOCK, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance settleLocked(Long userId, Long assetId, long amount,
                                ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.SETTLE_LOCKED, referenceType,
                referenceId, idempotencyKey);
    }

    @Transactional
    public Balance credit(Long userId, Long assetId, long amount,
                          ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.CREDIT, referenceType, referenceId,
                idempotencyKey);
    }

    /** Ledgered as FEE, which the sweep reads as revenue: a transfer is {@link #transferOut}, never this. */
    @Transactional
    public Balance debit(Long userId, Long assetId, long amount,
                         ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.DEBIT, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance deposit(Long userId, Long assetId, long amount,
                           ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.DEPOSIT, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance transferOut(Long userId, Long assetId, long amount,
                               ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.TRANSFER_OUT, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance transferIn(Long userId, Long assetId, long amount,
                              ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.TRANSFER_IN, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance payProfitShare(Long userId, Long assetId, long amount, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.PROFIT_SHARE_OUT, ReferenceType.PROFIT_SHARE,
                referenceId, idempotencyKey);
    }

    @Transactional
    public Balance receiveProfitShare(Long userId, Long assetId, long amount, String referenceId,
                                      String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.PROFIT_SHARE_IN, ReferenceType.PROFIT_SHARE,
                referenceId, idempotencyKey);
    }

    @Transactional
    public Balance sweepFees(Long userId, Long assetId, long amount,
                             ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.FEE_SWEEP, referenceType, referenceId,
                idempotencyKey);
    }

    @Transactional
    public Balance rebate(Long userId, Long assetId, long amount,
                          ReferenceType referenceType, String referenceId, String idempotencyKey) {
        return mutate(userId, assetId, amount, MovementKind.REBATE, referenceType, referenceId,
                idempotencyKey);
    }

    /** Replaying an {@code idempotencyKey} (a Kafka redelivery) is a no-op. */
    private Balance mutate(Long userId, Long assetId, long amount, MovementKind kind,
                           ReferenceType referenceType, String referenceId, String idempotencyKey) {
        Optional<LedgerEntry> alreadyApplied = ledgerEntries.findByIdempotencyKey(idempotencyKey);
        if (alreadyApplied.isPresent()) {
            return balances.findByUserIdAndAssetId(userId, assetId).orElseThrow();
        }
        Balance balance = balances.findForUpdate(userId, assetId)
                .orElseGet(() -> new Balance(userId, assetId));
        kind.mutation.accept(balance, amount);
        balance = balances.save(balance);
        ledgerEntries.save(new LedgerEntry(userId, assetId, kind.entryType, kind.signedAmount(amount),
                kind.balanceAfterField.applyAsLong(balance), referenceType, referenceId, idempotencyKey));
        changes.publishAfterCommit(balance);
        return balance;
    }

    public record LockRequest(Long userId, long amount, String referenceId, String idempotencyKey) {
    }

    /** One user once per call. Returns the users whose balance does not cover their lock; nothing of theirs is written. */
    @Transactional
    public Set<Long> lockAll(Long assetId, ReferenceType referenceType, List<LockRequest> requests) {
        Map<Long, Balance> held = new HashMap<>();
        for (Balance balance : balances.findAllForUpdate(assetId,
                requests.stream().map(LockRequest::userId).toList())) {
            held.put(balance.getUserId(), balance);
        }
        Set<Long> uncovered = new HashSet<>();
        List<Balance> locked = new ArrayList<>(requests.size());
        List<LedgerEntry> entries = new ArrayList<>(requests.size());
        for (LockRequest request : requests) {
            Balance balance = held.get(request.userId());
            if (balance == null || balance.getAvailable() < request.amount()) {
                uncovered.add(request.userId());
                continue;
            }
            MovementKind.LOCK.mutation.accept(balance, request.amount());
            locked.add(balance);
            entries.add(new LedgerEntry(request.userId(), assetId, MovementKind.LOCK.entryType,
                    MovementKind.LOCK.signedAmount(request.amount()),
                    MovementKind.LOCK.balanceAfterField.applyAsLong(balance), referenceType,
                    request.referenceId(), request.idempotencyKey()));
        }
        balances.saveAll(locked);
        ledgerEntries.saveAll(entries);
        locked.forEach(changes::publishAfterCommit);
        return uncovered;
    }

    public record PendingMovement(MovementKind kind, long amount, ReferenceType referenceType,
                                  String referenceId, String idempotencyKey) {
    }

    @Transactional
    public void applyBatch(Long userId, Long assetId, List<PendingMovement> movements) {
        List<String> keys = movements.stream().map(PendingMovement::idempotencyKey).toList();
        Set<String> alreadyApplied = new HashSet<>(ledgerEntries.findExistingIdempotencyKeys(keys));
        List<PendingMovement> newMovements = movements.stream()
                .filter(m -> !alreadyApplied.contains(m.idempotencyKey()))
                .toList();
        if (newMovements.isEmpty()) {
            return;
        }

        Balance balance = balances.findForUpdate(userId, assetId)
                .orElseGet(() -> new Balance(userId, assetId));
        List<LedgerEntry> entries = new ArrayList<>(newMovements.size());
        for (PendingMovement m : newMovements) {
            m.kind().mutation.accept(balance, m.amount());
            entries.add(new LedgerEntry(userId, assetId, m.kind().entryType,
                    m.kind().signedAmount(m.amount()), m.kind().balanceAfterField.applyAsLong(balance),
                    m.referenceType(), m.referenceId(), m.idempotencyKey()));
        }
        balances.save(balance);
        ledgerEntries.saveAll(entries);
        changes.publishAfterCommit(balance);
    }

    public enum MovementKind {
        LOCK(Balance::lock, Balance::getAvailable, LedgerEntryType.ORDER_LOCK, false),
        UNLOCK(Balance::unlock, Balance::getAvailable, LedgerEntryType.ORDER_UNLOCK, true),
        SETTLE_LOCKED(Balance::settleLocked, Balance::getLocked, LedgerEntryType.TRADE_DEBIT, false),
        CREDIT(Balance::credit, Balance::getAvailable, LedgerEntryType.TRADE_CREDIT, true),
        DEBIT(Balance::debit, Balance::getAvailable, LedgerEntryType.FEE, false),
        REBATE(Balance::credit, Balance::getAvailable, LedgerEntryType.REBATE, true),
        FEE_SWEEP(Balance::credit, Balance::getAvailable, LedgerEntryType.FEE_SWEEP, true),
        TRANSFER_OUT(Balance::debit, Balance::getAvailable, LedgerEntryType.TRANSFER_OUT, false),
        TRANSFER_IN(Balance::credit, Balance::getAvailable, LedgerEntryType.TRANSFER_IN, true),
        DEPOSIT(Balance::credit, Balance::getAvailable, LedgerEntryType.DEPOSIT, true),
        PROFIT_SHARE_OUT(Balance::debit, Balance::getAvailable, LedgerEntryType.PROFIT_SHARE_OUT, false),
        PROFIT_SHARE_IN(Balance::credit, Balance::getAvailable, LedgerEntryType.PROFIT_SHARE_IN, true);

        private final ObjLongConsumer<Balance> mutation;
        private final ToLongFunction<Balance> balanceAfterField;
        private final LedgerEntryType entryType;
        private final boolean positive;

        MovementKind(ObjLongConsumer<Balance> mutation, ToLongFunction<Balance> balanceAfterField,
                    LedgerEntryType entryType, boolean positive) {
            this.mutation = mutation;
            this.balanceAfterField = balanceAfterField;
            this.entryType = entryType;
            this.positive = positive;
        }

        private long signedAmount(long amount) {
            return positive ? amount : -amount;
        }
    }
}
