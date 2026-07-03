package ro.vspac.accountservice.listaccounts;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.port.AccountPersistencePort;

@RequiredArgsConstructor
public class ListAccountsService {

  private final AccountPersistencePort accountPersistencePort;

  public Page<Account> listAccounts(
      String customerId, AccountStatus status, String currency, Pageable pageable) {
    return accountPersistencePort.list(customerId, status, currency, pageable);
  }
}
