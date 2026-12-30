package app.saathi;

import com.zaxxer.hikari.HikariDataSource;
import io.github.cdimascio.dotenv.Dotenv;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication(
    exclude =
        org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration
            .class)
@EnableAsync
public class StudySaathi {
  public static void main(String[] args) {
    boolean express = Arrays.asList(args).contains("--express");
    var config = Dotenv.configure().directory(express ? "../backend" : ".");
    if (!express) config.ignoreIfMissing();
    var env = config.load();
    Map<String, Object> settings = new HashMap<>();
    for (String key :
        List.of(
            "PORT",
            "DATABASE_URL",
            "JWT_SECRET",
            "JWT_EXPIRES_IN",
            "GEMINI_API_KEY",
            "GEMINI_MODEL",
            "GEMINI_EMBEDDING_MODEL",
            "UPLOAD_DIR",
            "API_DOCS_ENABLED",
            "DB_MIGRATE",
            "CORS_ORIGINS")) {
      String value = env.get(key);
      if (value != null && !value.isBlank()) settings.put(key, value);
    }
    if (express) settings.putIfAbsent("UPLOAD_DIR", "../backend/uploads");
    SpringApplication app = new SpringApplication(StudySaathi.class);
    app.setDefaultProperties(settings);
    app.run(args);
  }

  @Bean
  Clock clock() {
    return Clock.systemDefaultZone();
  }

  @Bean(destroyMethod = "close")
  @org.springframework.boot.context.properties.ConfigurationProperties("spring.datasource.hikari")
  HikariDataSource dataSource(@Value("${saathi.database}") String url) {
    var source = new HikariDataSource();
    if (url.startsWith("jdbc:postgresql:")) source.setJdbcUrl(url);
    else {
      URI uri = URI.create(url);
      if (!"postgres".equals(uri.getScheme()) && !"postgresql".equals(uri.getScheme())
          || uri.getHost() == null)
        throw new IllegalArgumentException("Expected a PostgreSQL DATABASE_URL");
      if (uri.getRawUserInfo() != null) {
        String[] credentials = uri.getRawUserInfo().split(":", 2);
        source.setUsername(decode(credentials[0]));
        if (credentials.length > 1) source.setPassword(decode(credentials[1]));
      }
      source.setJdbcUrl(
          "jdbc:postgresql://"
              + uri.getHost()
              + (uri.getPort() < 0 ? "" : ":" + uri.getPort())
              + uri.getRawPath()
              + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()));
    }
    // PostgreSQL error details can contain row values, including email addresses.
    source.addDataSourceProperty("logServerErrorDetail", "false");
    source.setConnectionInitSql("SET TIME ZONE 'UTC'");
    return source;
  }

  private static String decode(String value) {
    return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
  }
}
