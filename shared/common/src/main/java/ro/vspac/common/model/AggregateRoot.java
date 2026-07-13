package ro.vspac.common.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Base class for aggregate roots.
 *
 * <p>Subclasses hold their business state in {@code final} fields and return new instances from
 * state-changing methods. The event queue here is the only mutable part of an aggregate — it
 * accumulates events within a single business operation and is drained by the feature service after
 * persistence succeeds.
 *
 * <p>Usage pattern:
 *
 * <pre>{@code
 * public Order cancel() {
 *     var cancelled = new Order(this.id, OrderStatus.CANCELLED, ...);
 *     cancelled.raise(new OrderCancelledEvent(this.id));
 *     return cancelled;
 * }
 * }</pre>
 *
 * The feature service then calls {@code pullEvents()} on the returned instance and dispatches the
 * events through the publisher port.
 */
// No abstract methods by design: subclasses provide business state; this class owns only
// the event queue. PMD's AbstractClassWithoutAbstractMethod doesn't apply here.
@SuppressWarnings("PMD.AbstractClassWithoutAbstractMethod")
public abstract class AggregateRoot {

  private final List<DomainEvent> domainEvents = new ArrayList<>();

  /**
   * Accumulates a domain event to be published after the aggregate is persisted. Call on the new
   * instance that will be returned to the caller, not on {@code this} before the state transition.
   */
  protected void raise(DomainEvent event) {
    domainEvents.add(event);
  }

  /**
   * Returns all accumulated events and clears the internal queue. The feature service calls this
   * once after persistence succeeds and dispatches the events through the publisher port.
   */
  public List<DomainEvent> pullEvents() {
    var snapshot = List.copyOf(domainEvents);
    domainEvents.clear();
    return snapshot;
  }
}
