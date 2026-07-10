package ro.vspac.accountservice.listaccounts;

import java.util.Currency;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.vspac.accountservice.model.AccountStatus;
import ro.vspac.accountservice.model.CustomerId;

/** Lists accounts with filtering and pagination. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ListAccountsController {

  private final ListAccountsService service;

  /** Returns a paginated list of accounts, optionally filtered. */
  @GetMapping("/accounts")
  public Page<AccountResponse> listAccounts(
      @RequestParam(required = false) String customerId,
      @RequestParam(required = false) AccountStatus status,
      @RequestParam(required = false) Currency currency,
      Pageable pageable) {
    CustomerId cid = customerId != null ? new CustomerId(customerId) : null;
    Page<?> raw = service.list(cid, status, currency, pageable);
    return raw.map(a -> AccountResponse.builder().build());
  }
}
