package app.saathi.auth;

import jakarta.persistence.*;
import java.time.*;

@Entity
@Table(name = "\"User\"")
class UserAccount {
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private String id;

  private String name;
  private String email;

  @Column(name = "\"passwordHash\"")
  private String passwordHash;

  @Column(name = "\"createdAt\"")
  private LocalDateTime createdAt;

  @Column(name = "\"updatedAt\"")
  private LocalDateTime updatedAt;

  protected UserAccount() {}

  UserAccount(String name, String email, String hash, Instant now) {
    this.name = name;
    this.email = email;
    passwordHash = hash;
    createdAt = updatedAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
  }

  public String getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getEmail() {
    return email;
  }

  String passwordHash() {
    return passwordHash;
  }
}
