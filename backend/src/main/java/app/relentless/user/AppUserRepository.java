package app.relentless.user;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Users. Row-level security only exposes the user bound to the transaction, so finding another
 * user by email goes through {@code AuthLookup} instead.
 */
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {}
