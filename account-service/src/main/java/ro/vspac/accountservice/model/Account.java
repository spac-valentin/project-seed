package ro.vspac.accountservice.model;

import java.time.Instant;
import lombok.Builder;
import lombok.NonNull;

/** An account and its ledger-adjacent bookkeeping fields. */
@Builder(toBuilder = true)
public record Account(
    @NonNull AccountId id,
    @NonNull String customerId,
    @NonNull String currency,
    @NonNull String displayName,
    @NonNull AccountStatus status,
    long balanceMinor,
    long overdraftLimitMinor,
    long nextEventSeq,
    @NonNull Instant openedAt,
    Instant closedAt,
    long version) {}
