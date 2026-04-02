package ro.vspac.persistence;

import java.util.List;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import ro.vspac.domain.model.User;
import ro.vspac.domain.port.UserRepository;

@RequiredArgsConstructor
public class UserJdbcRepository implements UserRepository {

  private static final org.springframework.jdbc.core.RowMapper<User> USER_ROW_MAPPER =
      (rs, rowNum) ->
          new User(
              rs.getLong("id"),
              rs.getString("first_name"),
              rs.getString("last_name"),
              rs.getString("email"),
              rs.getDate("date_of_birth").toLocalDate(),
              rs.getString("department"),
              rs.getString("role"));
  @NonNull private final JdbcClient jdbcClient;

  @NonNull @Override
  public List<User> search(@NonNull String query) {
    String pattern = "%" + query + "%";
    return jdbcClient
        .sql(
            """
                                SELECT id, first_name, last_name, email, date_of_birth, department, role
                                FROM users
                                WHERE first_name ILIKE :pattern
                                   OR last_name ILIKE :pattern
                                   OR email ILIKE :pattern
                                ORDER BY last_name, first_name
                                """)
        .param("pattern", pattern)
        .query(USER_ROW_MAPPER)
        .list();
  }

  @NonNull @Override
  public User save(@NonNull User user) {
    return jdbcClient
        .sql(
            """
                                INSERT INTO users (first_name, last_name, email, date_of_birth, department, role)
                                VALUES (:firstName, :lastName, :email, :dateOfBirth, :department, :role)
                                RETURNING *
                                """)
        .paramSource(user)
        .query(USER_ROW_MAPPER)
        .single();
  }
}
