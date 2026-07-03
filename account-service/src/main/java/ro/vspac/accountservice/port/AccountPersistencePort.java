package ro.vspac.accountservice.port;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;

/** Outbound port for querying accounts. */
public interface AccountPersistencePort {

  /**
   * Lists accounts matching the given filters, AND-combined. A {@code null} filter value means "no
   * constraint on that field".
   */
  Page<Account> list(String customerId, AccountStatus status, String currency, Pageable pageable);
}
