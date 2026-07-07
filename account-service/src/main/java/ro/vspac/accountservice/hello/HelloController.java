package ro.vspac.accountservice.hello;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sanity-check endpoint proving the service is running and serving HTTP. */
@RestController
@RequestMapping("/api/v1")
public class HelloController {

  @Operation(
      summary = "Sanity-check greeting",
      responses =
          @ApiResponse(
              responseCode = "200",
              content =
                  @Content(
                      mediaType = "application/json",
                      schema = @Schema(implementation = HelloResponse.class),
                      examples = @ExampleObject(value = "{\"message\":\"Hello\"}"))))
  @GetMapping("/hello")
  public HelloResponse hello() {
    return new HelloResponse("Hello");
  }
}
