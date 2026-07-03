package ro.vspac.accountservice.persistence;

import java.util.UUID;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import ro.vspac.accountservice.model.Account;
import ro.vspac.accountservice.model.AccountId;

@Mapper(componentModel = "default")
public interface AccountEntityMapper {

  @Mapping(target = "id", source = "id", qualifiedByName = "toAccountId")
  Account toDomain(AccountJpaEntity entity);

  @Mapping(target = "id", source = "id.value")
  AccountJpaEntity toEntity(Account account);

  @Named("toAccountId")
  default AccountId toAccountId(UUID id) {
    return new AccountId(id);
  }
}
