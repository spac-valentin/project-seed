package ro.vspac.accountservice.listaccounts;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;

/** Account resource representation returned by list and get endpoints. */
@Builder(toBuilder = true)
public record AccountResponse(
    UUID id,
    String customerId,
    String currency,
    String displayName,
    String status,
    long balanceMinor,
    long overdraftLimitMinor,
    Instant openedAt,
    Instant closedAt) {}
