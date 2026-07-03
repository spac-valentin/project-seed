package ro.vspac.accountservice.listaccounts;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;

@Builder(toBuilder = true)
public record AccountResponse(
    UUID id,
    String customerId,
    String currency,
    String displayName,
    String status,
    Instant openedAt,
    Instant closedAt) {}
