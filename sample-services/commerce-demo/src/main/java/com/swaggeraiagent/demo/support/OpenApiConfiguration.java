package com.swaggeraiagent.demo.support;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Publishes one OpenAPI document per pilot service at {@code /v3/api-docs/{group}}. The agent registers each
 * document as a separate service with its own business domain.
 */
@Configuration
class OpenApiConfiguration {

    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI baseOpenApi() {
        return new OpenAPI()
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    @Bean
    GroupedOpenApi customers() {
        return group("customers", "/customers/**", "Customer Service",
                "Look up customers of the caller's tenant and their order history.");
    }

    @Bean
    GroupedOpenApi orders() {
        return group("orders", "/orders/**", "Order Service",
                "Order details, cancellation eligibility and cancellation.");
    }

    @Bean
    GroupedOpenApi shipping() {
        return group("shipping", "/shipments/**", "Shipping Service",
                "Shipment tracking for orders.");
    }

    private static GroupedOpenApi group(String name, String paths, String title, String description) {
        return GroupedOpenApi.builder()
                .group(name)
                .pathsToMatch(paths)
                .addOpenApiCustomizer(api -> api.info(new Info().title(title).version("1.0.0").description(description)))
                .build();
    }
}
