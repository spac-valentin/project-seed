package ro.vspac.accountservice.integration;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.client.RestTestClient;
import ro.vspac.accountservice.config.TestcontainersConfiguration;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.persistence.AccountJpaEntity;
import ro.vspac.accountservice.persistence.AccountRepository;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ListAccountsIntegrationTest {

  @LocalServerPort private int port;

  @Autowired private AccountRepository accountRepository;

  private RestTestClient client() {
    return RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
  }

  @AfterEach
  void cleanUp() {
    accountRepository.deleteAll();
  }

  private AccountJpaEntity account(String customerId, AccountStatus status, String currency) {
    return AccountJpaEntity.builder()
        .id(UUID.randomUUID())
        .customerId(customerId)
        .currency(currency)
        .displayName("Account " + customerId)
        .status(status.name())
        .balanceMinor(0L)
        .overdraftLimitMinor(0L)
        .nextEventSeq(1L)
        .openedAt(Instant.now())
        .version(0L)
        .build();
  }

  @Test
  void shouldReturnEmptyPage_whenNoAccountsExist() {
    client()
        .get()
        .uri("/api/v1/accounts")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.content.length()")
        .isEqualTo(0)
        .jsonPath("$.totalElements")
        .isEqualTo(0)
        .jsonPath("$.empty")
        .isEqualTo(true);
  }

  @Test
  void shouldFilterByCustomerId_whenCustomerIdProvided() {
    // given
    accountRepository.save(account("cust-1", AccountStatus.OPEN, "USD"));
    accountRepository.save(account("cust-2", AccountStatus.OPEN, "USD"));

    // when / then
    client()
        .get()
        .uri("/api/v1/accounts?customerId=cust-1")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.content.length()")
        .isEqualTo(1)
        .jsonPath("$.content[0].customerId")
        .isEqualTo("cust-1");
  }

  @Test
  void shouldUseDefaultPageSize_whenSizeNotProvided() {
    IntStream.range(0, 3)
        .forEach(i -> accountRepository.save(account("cust-" + i, AccountStatus.OPEN, "USD")));

    client()
        .get()
        .uri("/api/v1/accounts")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.size")
        .isEqualTo(50);
  }

  @Test
  void shouldClampPageSize_whenSizeExceedsMaximum() {
    client()
        .get()
        .uri("/api/v1/accounts?size=10000")
        .exchange()
        .expectStatus()
        .isOk()
        .expectBody()
        .jsonPath("$.size")
        .isEqualTo(200);
  }

  @Test
  void shouldReturn400ProblemDetail_whenStatusFilterInvalid() {
    client()
        .get()
        .uri("/api/v1/accounts?status=BANANA")
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.BAD_REQUEST)
        .expectHeader()
        .contentType("application/problem+json");
  }
}
