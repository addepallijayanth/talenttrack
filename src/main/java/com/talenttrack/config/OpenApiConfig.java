package com.talenttrack.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/** Metadata for the generated OpenAPI document (served at /v3/api-docs, browsable at /swagger-ui.html). */
@Configuration
@OpenAPIDefinition(info = @Info(
        title = "TalentTrack API",
        version = "v1",
        description = "Create, view, update, delete, search and filter candidates. "
                + "Log in with recruiter / recruiter123 (full access) or viewer / viewer123 (read only)."))
@SecurityScheme(name = "basicAuth", type = SecuritySchemeType.HTTP, scheme = "basic")
public class OpenApiConfig {
}
