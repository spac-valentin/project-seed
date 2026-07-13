package ro.vspac.common.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AggregateRootTest {

  record TestEvent(Instant occurredAt) implements DomainEvent {}

  static class TestAggregate extends AggregateRoot {
    void emit(DomainEvent event) {
      raise(event);
    }
  }

  @Test
  void shouldAccumulateRaisedEvents() {
    // given
    var aggregate = new TestAggregate();
    var event1 = new TestEvent(Instant.now());
    var event2 = new TestEvent(Instant.now());

    // when
    aggregate.emit(event1);
    aggregate.emit(event2);

    // then
    assertThat(aggregate.pullEvents()).containsExactly(event1, event2);
  }

  @Test
  void shouldClearEventsAfterPull() {
    // given
    var aggregate = new TestAggregate();
    aggregate.emit(new TestEvent(Instant.now()));
    aggregate.pullEvents();

    // when
    var events = aggregate.pullEvents();

    // then
    assertThat(events).isEmpty();
  }

  @Test
  void shouldReturnUnmodifiableList() {
    // given
    var aggregate = new TestAggregate();

    // when
    var events = aggregate.pullEvents();

    // then
    assertThat(events).isUnmodifiable();
  }
}
