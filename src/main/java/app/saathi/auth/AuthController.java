package app.saathi.auth;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
class AuthController {
  private final BCryptPasswordEncoder encoder =
      new BCryptPasswordEncoder(BCryptPasswordEncoder.BCryptVersion.$2B, 10);
  private final Database db;
  private final Authentication auth;

  AuthController(Database db, Authentication auth) {
    this.db = db;
    this.auth = auth;
  }

  record Registration(
      @NotBlank @Size(min = 2, max = 50) String name,
      @Email @NotBlank @Pattern(regexp = ".+@.+[.].+") String email,
      @NotNull @Size(min = 6) String password) {}

  record Login(@NotBlank @Email String email, @NotEmpty String password) {}

  @GetMapping("/api/health")
  Row health() {
    return message("AI Study Companion API is running");
  }

  @PostMapping("/api/auth/register")
  @ResponseStatus(HttpStatus.CREATED)
  Row register(@Valid @RequestBody Registration form) {
    check(
        form.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
        "Password exceeds 72 bytes");
    try {
      return signed(
          db.insert(
              "User",
              row(
                  "name",
                  form.name(),
                  "email",
                  form.email(),
                  "passwordHash",
                  encoder.encode(form.password()))));
    } catch (DuplicateKeyException ex) {
      throw bad("User already exists");
    }
  }

  @PostMapping("/api/auth/login")
  Row login(@Valid @RequestBody Login form) {
    Row user = db.find("SELECT * FROM \"User\" WHERE email=?", form.email());
    if (user == null || !encoder.matches(form.password(), user.str("passwordHash")))
      throw new Failure(401, "Invalid email or password");
    return signed(user);
  }

  private Row signed(Row user) {
    return ok(user.only("id", "name", "email").with("token", auth.token(user.id())));
  }

  @GetMapping("/api/auth/me")
  Row me(@RequestAttribute Row account) {
    return ok(account);
  }
}
