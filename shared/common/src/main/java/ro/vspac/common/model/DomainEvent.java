package ro.vspac.common.model;

import java.time.Instant;

/** Marker interface for domain events raised by aggregate roots. */
public interface DomainEvent {
  Instant occurredAt();
}
