package ro.vspac.domain.port;

import java.util.List;
import lombok.NonNull;
import ro.vspac.domain.model.User;

public interface SearchUsersUseCase {
  @NonNull List<User> search(@NonNull String query);
}
