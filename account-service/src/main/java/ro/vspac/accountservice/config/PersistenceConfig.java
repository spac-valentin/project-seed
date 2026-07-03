package ro.vspac.accountservice.config;

import org.mapstruct.factory.Mappers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import ro.vspac.accountservice.persistence.AccountEntityMapper;
import ro.vspac.accountservice.persistence.AccountRepository;
import ro.vspac.accountservice.persistence.JpaAccountPersistenceAdapter;
import ro.vspac.accountservice.port.AccountPersistencePort;

@Configuration
@EnableJpaRepositories(basePackages = "ro.vspac.accountservice.persistence")
public class PersistenceConfig {

  @Bean
  public AccountEntityMapper accountEntityMapper() {
    return Mappers.getMapper(AccountEntityMapper.class);
  }

  @Bean
  public AccountPersistencePort accountPersistencePort(
      AccountRepository repository, AccountEntityMapper mapper) {
    return new JpaAccountPersistenceAdapter(repository, mapper);
  }
}
