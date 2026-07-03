package ro.vspac.accountservice.model;

import java.util.UUID;
import lombok.NonNull;

/** Typed identifier for {@link Account}. */
public record AccountId(@NonNull UUID value) {}
