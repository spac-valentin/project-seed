package ro.vspac.accountservice.model;

import java.time.Instant;
import java.util.Currency;
import lombok.Builder;

/** Domain entity representing a financial account. */
@Builder(toBuilder = true)
public record Account(
    AccountId id,
    CustomerId customerId,
    Currency currency,
    String displayName,
    AccountStatus status,
    long balanceMinor,
    long overdraftLimitMinor,
    long nextEventSeq,
    Instant openedAt,
    Instant closedAt) {}
