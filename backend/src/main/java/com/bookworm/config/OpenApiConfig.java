package com.bookworm.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadata for the generated /v3/api-docs (the hand-written contract is api/openapi.yaml). */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI bookwormOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Book Worm API (generated)").version("1.0.0")
                        .description("Generated from the Spring controllers; the contract is api/openapi.yaml."))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
