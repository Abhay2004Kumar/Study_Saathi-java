package app.saathi.core;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import java.util.*;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
class OpenApiConfig {
  @Bean
  OpenAPI studyApi() {
    return new OpenAPI()
        .info(new Info().title("AI Study Saathi").version("1"))
        .components(
            new Components()
                .addSecuritySchemes(
                    "bearer",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")));
  }

  @Bean
  OpenApiCustomizer authenticatedRoutes() {
    var anonymous = Set.of("/api/health", "/api/auth/login", "/api/auth/register");
    return api ->
        api.getPaths()
            .forEach(
                (path, item) -> {
                  if (!anonymous.contains(path))
                    item.readOperations()
                        .forEach(
                            op -> op.addSecurityItem(new SecurityRequirement().addList("bearer")));
                });
  }
}
