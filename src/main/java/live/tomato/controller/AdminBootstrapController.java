package live.tomato.controller;

import live.tomato.dto.ActorResponse;
import live.tomato.service.AdminBootstrapService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@ConditionalOnProperty(name = "tomato.admin.bootstrap-enabled", havingValue = "true")
public class AdminBootstrapController {
  private final AdminBootstrapService bootstrapService;

  public AdminBootstrapController(AdminBootstrapService bootstrapService) {
    this.bootstrapService = bootstrapService;
  }

  @PostMapping("/bootstrap")
  public ActorResponse bootstrap(
      @RequestHeader("X-Admin-Bootstrap-Key") String bootstrapKey) {
    return bootstrapService.createFirstAdmin(bootstrapKey);
  }
}
