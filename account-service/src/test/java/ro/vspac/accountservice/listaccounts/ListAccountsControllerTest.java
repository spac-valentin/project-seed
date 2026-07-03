package ro.vspac.accountservice.listaccounts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.instancio.Instancio;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountStatus;

@WebMvcTest(ListAccountsController.class)
class ListAccountsControllerTest {

  private static final String ACCOUNTS_URI = "/api/v1/accounts";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ListAccountsService listAccountsService;

  @MockitoBean private AccountResponseMapper accountResponseMapper;

  @Test
  void shouldReturnEmptyPage_whenNoAccountsExist() throws Exception {
    // given
    Page<Account> emptyPage = new PageImpl<>(java.util.List.of());
    when(listAccountsService.listAccounts(isNull(), isNull(), isNull(), any()))
        .thenReturn(emptyPage);

    // when
    var result = mockMvc.perform(get(ACCOUNTS_URI));

    // then
    result
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content").isEmpty())
        .andExpect(jsonPath("$.totalElements").value(0))
        .andExpect(jsonPath("$.empty").value(true));
  }

  @Test
  void shouldReturnMappedAccounts_whenAccountsExist() throws Exception {
    // given
    var account = Instancio.create(Account.class);
    var response = Instancio.create(AccountResponse.class);
    Page<Account> page = new PageImpl<>(java.util.List.of(account));
    when(listAccountsService.listAccounts(isNull(), isNull(), isNull(), any())).thenReturn(page);
    when(accountResponseMapper.toResponse(account)).thenReturn(response);

    // when
    var result = mockMvc.perform(get(ACCOUNTS_URI));

    // then
    result.andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1));
  }

  @Test
  void shouldReturn400ProblemDetail_whenStatusFilterInvalid() throws Exception {
    // when
    var result = mockMvc.perform(get(ACCOUNTS_URI).param("status", "BANANA"));

    // then
    result
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Invalid value 'BANANA' for filter 'status'"));
  }

  @Test
  void shouldFilterByCustomerIdAndStatus_whenBothProvided() throws Exception {
    // given
    Page<Account> emptyPage = new PageImpl<>(java.util.List.of());
    when(listAccountsService.listAccounts(eq("cust-1"), eq(AccountStatus.FROZEN), isNull(), any()))
        .thenReturn(emptyPage);

    // when
    var result =
        mockMvc.perform(get(ACCOUNTS_URI).param("customerId", "cust-1").param("status", "FROZEN"));

    // then
    result.andExpect(status().isOk());
  }
}
