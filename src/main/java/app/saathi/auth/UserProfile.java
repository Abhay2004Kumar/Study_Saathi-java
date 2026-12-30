package app.saathi.auth;

import java.time.*;

public record UserProfile(
    String id, String name, String email, Instant createdAt, Instant updatedAt) {
  public UserProfile(
      String id, String name, String email, LocalDateTime createdAt, LocalDateTime updatedAt) {
    this(id, name, email, createdAt.toInstant(ZoneOffset.UTC), updatedAt.toInstant(ZoneOffset.UTC));
  }
}
