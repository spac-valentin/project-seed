package ro.vspac.accountservice.exception;

/** Thrown when a query filter carries a value that cannot be parsed into its domain type. */
public class InvalidFilterValueException extends AccountServiceException {

  public InvalidFilterValueException(String field, String value, Throwable cause) {
    super("Invalid value '%s' for filter '%s'".formatted(value, field), cause);
  }
}
