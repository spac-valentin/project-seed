package ro.vspac.accountservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ro.vspac.accountservice.listaccounts.ListAccountsService;
import ro.vspac.accountservice.port.AccountPersistencePort;

/** Wires list-accounts feature beans. */
@Configuration
public class ListAccountsConfig {

  @Bean
  ListAccountsService listAccountsService(AccountPersistencePort persistencePort) {
    return new ListAccountsService(persistencePort);
  }
}
