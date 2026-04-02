package ro.vspac.domain.port;

import java.util.List;
import lombok.NonNull;
import ro.vspac.domain.model.User;

public interface UserRepository {
  @NonNull List<User> search(@NonNull String query);

  @NonNull User save(@NonNull User user);
}
