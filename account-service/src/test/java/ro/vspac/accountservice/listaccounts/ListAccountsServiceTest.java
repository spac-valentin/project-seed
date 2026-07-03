package ro.vspac.accountservice.listaccounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import org.instancio.Instancio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.port.AccountPersistencePort;

@ExtendWith(MockitoExtension.class)
class ListAccountsServiceTest {

  @Mock private AccountPersistencePort accountPersistencePort;

  @Test
  void shouldDelegateToPort_whenListingAccounts() {
    // given
    var service = new ListAccountsService(accountPersistencePort);
    var pageable = PageRequest.of(0, 50);
    Page<Account> expected = new PageImpl<>(Instancio.ofList(Account.class).size(2).create());
    when(accountPersistencePort.list("cust-1", AccountStatus.OPEN, "USD", pageable))
        .thenReturn(expected);

    // when
    var result = service.listAccounts("cust-1", AccountStatus.OPEN, "USD", pageable);

    // then
    assertThat(result).isEqualTo(expected);
  }
}
