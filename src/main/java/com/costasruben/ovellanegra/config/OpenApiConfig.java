package com.costasruben.ovellanegra.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Contrato del API (/v3/api-docs, /swagger-ui/index.html) con el JWT como esquema de seguridad. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openApi(@Value("${project.version:dev}") String version) {
        return new OpenAPI()
                .info(new Info().title("OvellaNegra API").version(version)
                        .description("Backend SaaS de restaurante: TPV, cocina, carta QR y backoffice."))
                .components(new Components().addSecuritySchemes("jwt",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("jwt"));
    }
}
