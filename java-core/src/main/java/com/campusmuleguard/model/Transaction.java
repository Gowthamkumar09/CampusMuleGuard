package com.campusmuleguard.model;

import java.time.Instant;
import java.util.Objects;

/** Immutable transaction. Amounts are in INR paise-free whole rupees for demo clarity;
 *  production systems should use minor units (paise) as long. */
public record Transaction(String id, String accountId, String counterpartyId,
                          Direction direction, long amountInr, Instant timestamp,
                          long balanceAfterInr) {
    public Transaction {
        Objects.requireNonNull(id); Objects.requireNonNull(accountId);
        Objects.requireNonNull(counterpartyId); Objects.requireNonNull(direction);
        Objects.requireNonNull(timestamp);
        if (id.isBlank() || accountId.isBlank() || counterpartyId.isBlank())
            throw new IllegalArgumentException("ids must not be blank");
        // Caps mirror the Python validator and keep long sums overflow-safe
        // for any realistic window (100k rows x Rs.1 crore << Long.MAX_VALUE).
        if (amountInr <= 0 || amountInr > 10_000_000L)
            throw new IllegalArgumentException("amount out of allowed range");
        if (balanceAfterInr < 0 || balanceAfterInr > 1_000_000_000_000L)
            throw new IllegalArgumentException("balance out of allowed range");
    }
    public enum Direction { IN, OUT }
    public boolean isIn() { return direction == Direction.IN; }
    public boolean isOut() { return direction == Direction.OUT; }
    public boolean isRoundAmount() { return amountInr % 1000 == 0; }
}
