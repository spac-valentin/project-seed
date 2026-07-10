package ro.vspac.accountservice.model;

import java.util.UUID;

/** Typed wrapper for account identifiers. */
public record AccountId(UUID value) {

  /** Creates an AccountId from a UUID. */
  public static AccountId of(UUID value) {
    return new AccountId(value);
  }
}
