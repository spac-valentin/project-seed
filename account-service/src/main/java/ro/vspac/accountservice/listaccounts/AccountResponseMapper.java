package ro.vspac.accountservice.listaccounts;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import ro.vspac.accountservice.model.Account;

@Mapper(componentModel = "default")
public interface AccountResponseMapper {

  @Mapping(target = "id", source = "id.value")
  AccountResponse toResponse(Account account);
}
