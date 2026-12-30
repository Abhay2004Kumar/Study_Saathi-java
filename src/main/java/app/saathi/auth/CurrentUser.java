package app.saathi.auth;

import io.swagger.v3.oas.annotations.Parameter;
import java.lang.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@AuthenticationPrincipal(expression = "id")
@Parameter(hidden = true)
public @interface CurrentUser {}
