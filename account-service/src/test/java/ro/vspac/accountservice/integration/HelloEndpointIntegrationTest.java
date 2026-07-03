package ro.vspac.accountservice.integration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;
import ro.vspac.accountservice.config.TestcontainersConfiguration;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class HelloEndpointIntegrationTest {

  @LocalServerPort private int port;

  @Test
  void shouldReturnGreeting_whenHelloRequestedAgainstRunningContext() {
    // given
    RestTestClient client =
        RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();

    // when / then
    client
        .get()
        .uri("/api/v1/hello")
        .exchange()
        .expectStatus()
        .isOk()
        .expectHeader()
        .contentType(MediaType.APPLICATION_JSON)
        .expectBody()
        .json("{\"message\":\"Hello\"}", JsonCompareMode.STRICT);
  }
}
