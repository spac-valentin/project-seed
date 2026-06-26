package ro.vspac.accountservice.hello;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HelloController {

  @GetMapping("/api/v1/hello")
  @Operation(
      summary = "Sanity-check endpoint",
      description = "Returns a fixed greeting to prove the service is running end-to-end.",
      responses = {
        @ApiResponse(
            responseCode = "200",
            description = "Greeting returned",
            content =
                @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = HelloResponse.class),
                    examples = @ExampleObject(value = "{\"message\":\"Hello\"}")))
      })
  public HelloResponse hello() {
    return new HelloResponse("Hello");
  }
}
