package ro.vspac.accountservice.exception;

/** Base type for all domain exceptions raised by account-service. */
public class AccountServiceException extends RuntimeException {

  public AccountServiceException(String message) {
    super(message);
  }

  public AccountServiceException(String message, Throwable cause) {
    super(message, cause);
  }
}
