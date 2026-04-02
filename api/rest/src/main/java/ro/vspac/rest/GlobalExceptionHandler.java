package ro.vspac.rest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(MethodArgumentNotValidException.class)
  private ResponseEntity<Void> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
    BindingResult bindingResult = e.getBindingResult();
    log.error(bindingResult.getFieldError().getDefaultMessage());
    return ResponseEntity.badRequest().build();
  }
}
