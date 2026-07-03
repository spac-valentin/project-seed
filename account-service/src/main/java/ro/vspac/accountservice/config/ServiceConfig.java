package ro.vspac.accountservice.config;

import org.mapstruct.factory.Mappers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ro.vspac.accountservice.listaccounts.AccountResponseMapper;
import ro.vspac.accountservice.listaccounts.ListAccountsService;
import ro.vspac.accountservice.port.AccountPersistencePort;

@Configuration
public class ServiceConfig {

  @Bean
  public AccountResponseMapper accountResponseMapper() {
    return Mappers.getMapper(AccountResponseMapper.class);
  }

  @Bean
  public ListAccountsService listAccountsService(AccountPersistencePort accountPersistencePort) {
    return new ListAccountsService(accountPersistencePort);
  }
}
