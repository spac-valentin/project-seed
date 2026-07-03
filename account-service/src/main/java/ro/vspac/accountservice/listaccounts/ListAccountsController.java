package ro.vspac.accountservice.listaccounts;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.vspac.accountservice.exception.InvalidFilterValueException;
import ro.vspac.accountservice.model.AccountStatus;

@RestController
@RequiredArgsConstructor
public class ListAccountsController {

  private final ListAccountsService listAccountsService;
  private final AccountResponseMapper accountResponseMapper;

  @GetMapping("/api/v1/accounts")
  @Operation(
      summary = "List accounts",
      description =
          "Lists accounts with optional AND-combined filters (customerId, status, currency)."
              + " Unknown filter values (e.g. status=BANANA) return 400. Paginated via page/size/sort"
              + " query params; default sort is openedAt,DESC; default page size is 50; page size is"
              + " clamped to a maximum of 200.",
      responses = {
        @ApiResponse(
            responseCode = "200",
            description = "Page of accounts",
            content =
                @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    examples =
                        @ExampleObject(
                            value =
                                "{\"content\":[],\"totalElements\":0,\"totalPages\":0,"
                                    + "\"number\":0,\"size\":50,\"first\":true,\"last\":true,"
                                    + "\"numberOfElements\":0,\"empty\":true}"))),
        @ApiResponse(
            responseCode = "400",
            description = "An unknown filter value was supplied (e.g. status=BANANA)",
            content = @Content(mediaType = "application/problem+json"))
      })
  public Page<AccountResponse> listAccounts(
      @Parameter(description = "Filter by exact customer id") @RequestParam(required = false)
          String customerId,
      @Parameter(description = "Filter by account status (OPEN, FROZEN, CLOSED)")
          @RequestParam(required = false)
          String status,
      @Parameter(description = "Filter by exact ISO 4217 currency code")
          @RequestParam(required = false)
          String currency,
      @PageableDefault(size = 50, sort = "openedAt", direction = Sort.Direction.DESC)
          Pageable pageable) {
    AccountStatus parsedStatus = parseStatus(status);
    return listAccountsService
        .listAccounts(customerId, parsedStatus, currency, pageable)
        .map(accountResponseMapper::toResponse);
  }

  private AccountStatus parseStatus(String status) {
    if (status == null) {
      return null;
    }
    try {
      return AccountStatus.valueOf(status);
    } catch (IllegalArgumentException e) {
      throw new InvalidFilterValueException("status", status, e);
    }
  }
}
