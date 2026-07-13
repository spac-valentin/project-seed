package ro.vspac.accountservice.hello;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class HelloController {

  @GetMapping("/hello")
  HelloResponse hello() {
    return new HelloResponse("hello");
  }
}
