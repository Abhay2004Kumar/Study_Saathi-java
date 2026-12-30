package app.saathi.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.Query;

interface UserRepository
    extends org.springframework.data.jpa.repository.JpaRepository<UserAccount, String> {
  Optional<UserAccount> findByEmail(String email);

  boolean existsByEmail(String email);

  @Query(
      "select new app.saathi.auth.UserProfile(u.id,u.name,u.email,u.createdAt,u.updatedAt) from UserAccount u where u.id=:id")
  Optional<UserProfile> profile(String id);
}
