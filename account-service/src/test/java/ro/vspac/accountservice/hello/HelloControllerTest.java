package ro.vspac.accountservice.hello;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class HelloControllerTest {

  private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HelloController()).build();

  @Test
  void shouldReturnGreeting_whenHelloRequested() throws Exception {
    // when
    var result = mockMvc.perform(get("/api/v1/hello"));

    // then
    result
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.message", is("Hello")));
  }

  @Test
  void shouldReturn405_whenPostRequested() throws Exception {
    // when
    var result = mockMvc.perform(post("/api/v1/hello"));

    // then
    result.andExpect(status().isMethodNotAllowed());
  }

  @Test
  void shouldReturn404_whenUnknownSubPathRequested() throws Exception {
    // when
    var result = mockMvc.perform(get("/api/v1/hello/anything"));

    // then
    result.andExpect(status().isNotFound());
  }
}
