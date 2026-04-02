package ro.vspac.domain.port;

import lombok.NonNull;
import ro.vspac.domain.model.User;

public interface AddUserUseCase {

  @NonNull User addUser(@NonNull User user);
}
