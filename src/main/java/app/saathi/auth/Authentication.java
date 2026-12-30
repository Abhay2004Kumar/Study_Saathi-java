package app.saathi.auth;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import com.auth0.jwt.*;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.*;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;

@org.springframework.stereotype.Component
class Authentication {
  private final Algorithm algorithm;
  private final JWTVerifier verifier;
  private final Duration expiry;

  Authentication(
      @Value("${saathi.secret}") String secret, @Value("${saathi.expiry}") Duration expiry) {
    if (secret.isBlank() || expiry.isNegative() || expiry.isZero())
      throw new IllegalStateException("Invalid JWT settings");
    this.expiry = expiry;
    algorithm = Algorithm.HMAC256(secret);
    verifier = JWT.require(algorithm).withClaimPresence("exp").build();
  }

  String token(String id) {
    Instant now = Instant.now();
    return JWT.create()
        .withClaim("id", id)
        .withIssuedAt(now)
        .withExpiresAt(now.plus(expiry))
        .sign(algorithm);
  }

  String verify(String token) {
    try {
      var jwt = verifier.verify(token);
      String id = jwt.getClaim("id").asString();
      if (id == null || id.isBlank() || jwt.getExpiresAt() == null)
        throw new Failure(401, "Not authorized, token failed");
      return id;
    } catch (TokenExpiredException e) {
      throw new Failure(401, "Not authorized, token expired");
    } catch (JWTVerificationException e) {
      throw new Failure(401, "Not authorized, token failed");
    }
  }
}
