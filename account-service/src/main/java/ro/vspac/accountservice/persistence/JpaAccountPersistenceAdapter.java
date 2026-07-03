package ro.vspac.accountservice.persistence;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.port.AccountPersistencePort;

@RequiredArgsConstructor
public class JpaAccountPersistenceAdapter implements AccountPersistencePort {

  private final AccountRepository repository;
  private final AccountEntityMapper mapper;

  @Override
  @Transactional(readOnly = true)
  public Page<Account> list(
      String customerId, AccountStatus status, String currency, Pageable pageable) {
    var spec =
        AccountSpecifications.matching(customerId, status == null ? null : status.name(), currency);
    return repository.findAll(spec, pageable).map(mapper::toDomain);
  }
}
