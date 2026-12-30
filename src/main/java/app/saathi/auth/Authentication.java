package app.saathi.auth;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import com.auth0.jwt.*;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.*;
import jakarta.servlet.http.*;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class Authentication implements WebMvcConfigurer, HandlerInterceptor {
  private final Algorithm algorithm;
  private final JWTVerifier verifier;
  private final Duration expiry;
  private final Database db;
  private final String[] origins;

  Authentication(
      Database db,
      @Value("${saathi.secret}") String secret,
      @Value("${saathi.expiry}") Duration expiry,
      @Value("${saathi.origins}") String[] origins) {
    if (secret.isBlank() || expiry.isNegative() || expiry.isZero())
      throw new IllegalStateException("Invalid JWT settings");
    this.db = db;
    this.origins = origins;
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

  @Override
  public void addCorsMappings(CorsRegistry registry) {
    registry
        .addMapping("/**")
        .allowedOrigins(origins)
        .allowedMethods("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS", "HEAD");
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry
        .addInterceptor(this)
        .addPathPatterns("/api/**", "/uploads/**")
        .excludePathPatterns("/api/health", "/api/auth/register", "/api/auth/login");
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    if ("OPTIONS".equals(request.getMethod())) return true;
    String header = request.getHeader("Authorization");
    if (header == null || !header.startsWith("Bearer "))
      throw new Failure(401, "Not authorized, no token");
    String id;
    try {
      id = verifier.verify(header.substring(7)).getClaim("id").asString();
    } catch (TokenExpiredException ex) {
      throw new Failure(401, "Not authorized, token expired");
    } catch (JWTVerificationException ex) {
      throw new Failure(401, "Not authorized, token failed");
    }
    Row account =
        db.find("SELECT id,name,email,\"createdAt\",\"updatedAt\" FROM \"User\" WHERE id=?", id);
    if (account == null) throw new Failure(401, "Not authorized, user not found");
    request.setAttribute("account", account);
    request.setAttribute("user", id);
    return true;
  }
}
