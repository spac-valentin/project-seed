package ro.vspac.accountservice.listaccounts;

import java.util.Currency;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.model.CustomerId;
import ro.vspac.accountservice.port.AccountPersistencePort;

/** Lists accounts with optional filtering and pagination. */
@RequiredArgsConstructor
public class ListAccountsService {

  private final AccountPersistencePort persistencePort;

  /** Returns a page of accounts matching the given filters. */
  public Page<Account> list(
      CustomerId customerId, AccountStatus status, Currency currency, Pageable pageable) {
    return persistencePort.list(customerId, status, currency, pageable);
  }
}
