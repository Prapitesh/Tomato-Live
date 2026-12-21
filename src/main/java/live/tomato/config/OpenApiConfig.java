package live.tomato.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
  @Bean
  OpenAPI tomatoOpenApi() {
    return new OpenAPI()
        .info(new Info().title("Tomato Live API").version("1.0"))
        .components(
            new Components()
                .addSecuritySchemes(
                    "bearerAuth",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
  }

  @Bean
  OpenApiCustomizer publicEndpointSecurity() {
    return api -> {
      if (api.getPaths() == null) return;
      api.getPaths()
          .values()
          .forEach(
              item ->
                  item.readOperations()
                      .forEach(
                          op -> {
                            var responses = op.getResponses();
                            if (responses == null) return;
                            for (var error :
                                java.util.Map.of(
                                        "400",
                                        "Invalid request",
                                        "401",
                                        "Authentication or signature invalid",
                                        "403",
                                        "Access denied",
                                        "404",
                                        "Resource not found",
                                        "409",
                                        "State conflict",
                                        "500",
                                        "Internal error")
                                    .entrySet()) {
                              responses.putIfAbsent(
                                  error.getKey(),
                                  new io.swagger.v3.oas.models.responses.ApiResponse()
                                      .description(error.getValue()));
                            }
                          }));
      for (String path :
          java.util.List.of("/api/eval/actors", "/api/admin/bootstrap", "/api/payments/webhook")) {
        var item = api.getPaths().get(path);
        if (item != null && item.getPost() != null) {
          item.getPost().setSecurity(java.util.List.of());
        }
      }
    };
  }
}
