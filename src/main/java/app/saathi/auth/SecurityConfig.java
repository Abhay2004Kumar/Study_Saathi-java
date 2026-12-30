package app.saathi.auth;

import app.saathi.core.Api;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class SecurityConfig {
  @Bean
  BCryptPasswordEncoder encoder() {
    return new BCryptPasswordEncoder(BCryptPasswordEncoder.BCryptVersion.$2B, 10);
  }

  @Bean
  SecurityFilterChain security(
      HttpSecurity http,
      Authentication tokens,
      UserRepository users,
      ObjectMapper json,
      @Value("${saathi.origins}") List<String> origins)
      throws Exception {
    var cors = new CorsConfiguration();
    cors.setAllowedOrigins(origins);
    cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS", "HEAD"));
    cors.setAllowedHeaders(List.of("*"));
    return http.cors(c -> c.configurationSource(request -> cors))
        // Authentication only accepts a bearer token in the Authorization header.
        .csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .requestCache(c -> c.disable())
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(
                        "/api/health",
                        "/api/auth/register",
                        "/api/auth/login",
                        "/actuator/health",
                        "/actuator/health/**",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml",
                        "/swagger-ui.html",
                        "/swagger-ui/**")
                    .permitAll()
                    .requestMatchers("/api/**", "/uploads/**")
                    .authenticated()
                    .anyRequest()
                    .denyAll())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                    (request, response, ex) -> {
                      String reason = (String) request.getAttribute("authError");
                      response.setStatus(401);
                      response.setHeader("WWW-Authenticate", "Bearer");
                      response.setContentType("application/json");
                      json.writeValue(
                          response.getOutputStream(),
                          new Api.Problem(reason == null ? "Not authorized, no token" : reason));
                    }))
        .addFilterBefore(new BearerFilter(tokens, users), AnonymousAuthenticationFilter.class)
        .build();
  }

  private static final class BearerFilter extends OncePerRequestFilter {
    private final Authentication tokens;
    private final UserRepository users;

    BearerFilter(Authentication tokens, UserRepository users) {
      this.tokens = tokens;
      this.users = users;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws IOException, ServletException {
      String header = request.getHeader("Authorization");
      if (header != null && header.startsWith("Bearer ")) {
        try {
          var account =
              users
                  .profile(tokens.verify(header.substring(7)))
                  .orElseThrow(() -> new Api.Failure(401, "Not authorized, user not found"));
          var context = SecurityContextHolder.createEmptyContext();
          context.setAuthentication(
              UsernamePasswordAuthenticationToken.authenticated(account, null, List.of()));
          SecurityContextHolder.setContext(context);
        } catch (Api.Failure e) {
          request.setAttribute("authError", e.getMessage());
        }
      }
      chain.doFilter(request, response);
    }
  }
}
