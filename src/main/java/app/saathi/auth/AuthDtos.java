package app.saathi.auth;

import jakarta.validation.constraints.*;

public final class AuthDtos {
  private AuthDtos() {}

  public record Registration(
      @NotBlank @Size(min = 2, max = 50) String name,
      @Size(max = 320) @Email @NotBlank @Pattern(regexp = ".+@.+[.].+") String email,
      @NotNull @Size(min = 6) String password) {}

  public record Login(
      @NotBlank @Size(max = 320) @Email String email, @NotEmpty @Size(max = 256) String password) {}

  public record SignedUser(String id, String name, String email, String token) {}
}
