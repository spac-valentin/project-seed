package ro.vspac.accountservice.port;

import java.util.Currency;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.model.CustomerId;

/** Outbound port for account persistence operations. */
public interface AccountPersistencePort {

  /** Lists accounts matching the given filters with pagination. */
  Page<Account> list(
      @Nullable CustomerId customerId,
      @Nullable AccountStatus status,
      @Nullable Currency currency,
      Pageable pageable);
}
