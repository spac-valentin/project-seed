package ro.vspac.domain.usecase;

import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import ro.vspac.domain.model.User;
import ro.vspac.domain.port.AddUserUseCase;
import ro.vspac.domain.port.UserRepository;

@RequiredArgsConstructor
public class AddUserService implements AddUserUseCase {
  @NonNull private final UserRepository userRepository;

  @NonNull @Override
  public User addUser(@NonNull User user) {
    return userRepository.save(user);
  }
}
