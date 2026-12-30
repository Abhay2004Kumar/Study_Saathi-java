package app.saathi.auth;

import static app.saathi.auth.AuthDtos.*;
import static app.saathi.core.Api.*;

import java.time.Clock;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AuthService {
  private final UserRepository users;
  private final PasswordEncoder encoder;
  private final Authentication tokens;
  private final UserMapper mapper;
  private final Clock clock;
  private final String dummyHash;

  AuthService(
      UserRepository users,
      PasswordEncoder encoder,
      Authentication tokens,
      UserMapper mapper,
      Clock clock) {
    this.users = users;
    this.encoder = encoder;
    this.tokens = tokens;
    this.mapper = mapper;
    this.clock = clock;
    dummyHash = encoder.encode(java.util.UUID.randomUUID().toString());
  }

  @Transactional
  public SignedUser register(Registration form) {
    check(bytes(form.password()) <= 72, "Password exceeds 72 bytes");
    var account =
        new UserAccount(
            form.name(), form.email(), encoder.encode(form.password()), clock.instant());
    if (users.existsByEmail(form.email())) throw bad("User already exists");
    // A concurrent registration may still win the database uniqueness check.
    try {
      return signed(users.saveAndFlush(account));
    } catch (org.springframework.dao.DataIntegrityViolationException e) {
      if (e.getMostSpecificCause() instanceof java.sql.SQLException sql
          && "23505".equals(sql.getSQLState())) throw bad("User already exists");
      throw e;
    }
  }

  @Transactional(readOnly = true)
  public SignedUser login(Login form) {
    var account = users.findByEmail(form.email()).orElse(null);
    if (bytes(form.password()) > 72
        || !encoder.matches(form.password(), account == null ? dummyHash : account.passwordHash())
        || account == null) throw new Failure(401, "Invalid email or password");
    return signed(account);
  }

  private static int bytes(String value) {
    return value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
  }

  private SignedUser signed(UserAccount account) {
    return mapper.signed(account, tokens.token(account.getId()));
  }
}
