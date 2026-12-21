package live.tomato.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
  @Bean
  OpenAPI tomatoOpenApi() {
    return new OpenAPI()
        .info(new Info().title("Tomato Live API").version("1.0"))
        .components(new Components().addSecuritySchemes("bearerAuth",
            new SecurityScheme().type(SecurityScheme.Type.HTTP)
                .scheme("bearer").bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
  }

  @Bean
  OpenApiCustomizer publicEndpointSecurity() {
    return api -> {
      if (api.getPaths() == null) return;
      for (String path : java.util.List.of("/api/eval/actors", "/api/payments/webhook")) {
        var item = api.getPaths().get(path);
        if (item != null && item.getPost() != null) {
          item.getPost().setSecurity(java.util.List.of());
        }
      }
    };
  }
}
