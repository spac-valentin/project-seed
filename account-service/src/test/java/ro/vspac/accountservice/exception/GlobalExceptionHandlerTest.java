package ro.vspac.accountservice.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @Test
  void shouldReturn400ProblemDetail_whenInvalidFilterValueThrown() {
    // given
    var exception =
        new InvalidFilterValueException("status", "BANANA", new IllegalArgumentException());

    // when
    var problem = handler.handleInvalidFilterValue(exception);

    // then
    assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    assertThat(problem.getTitle()).isEqualTo("Invalid filter value");
    assertThat(problem.getDetail()).isEqualTo("Invalid value 'BANANA' for filter 'status'");
  }
}
