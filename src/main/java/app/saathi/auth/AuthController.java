package app.saathi.auth;

import static app.saathi.auth.AuthDtos.*;
import static app.saathi.core.Api.*;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class AuthController {
  private final AuthService auth;

  AuthController(AuthService auth) {
    this.auth = auth;
  }

  @GetMapping("/api/health")
  Message health() {
    return message("AI Study Companion API is running");
  }

  @PostMapping("/api/auth/register")
  @ResponseStatus(HttpStatus.CREATED)
  Response<SignedUser> register(@Valid @RequestBody Registration form) {
    return ok(auth.register(form));
  }

  @PostMapping("/api/auth/login")
  Response<SignedUser> login(@Valid @RequestBody Login form) {
    return ok(auth.login(form));
  }

  @GetMapping("/api/auth/me")
  Response<UserProfile> me(@AuthenticationPrincipal UserProfile account) {
    return ok(account);
  }
}
