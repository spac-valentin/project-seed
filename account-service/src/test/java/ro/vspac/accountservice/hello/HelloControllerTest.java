package ro.vspac.accountservice.hello;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(HelloController.class)
class HelloControllerTest {

  @Autowired private MockMvc mockMvc;

  @Test
  void shouldReturnHelloGreeting() throws Exception {
    // when / then
    mockMvc
        .perform(get("/api/v1/hello"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.message").value("Hello"));
  }

  @Test
  void shouldRejectPostMethod() throws Exception {
    // when / then
    mockMvc.perform(post("/api/v1/hello")).andExpect(status().isMethodNotAllowed());
  }

  @Test
  void shouldReturnNotFound_whenPathHasExtraSegment() throws Exception {
    // when / then
    mockMvc.perform(get("/api/v1/hello/anything")).andExpect(status().isNotFound());
  }
}
