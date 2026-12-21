package live.tomato.controller;

import jakarta.validation.Valid;
import live.tomato.dto.SupportRequest;
import live.tomato.dto.SupportResponse;
import live.tomato.security.AuthenticatedActor;
import live.tomato.service.SupportService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
public class SupportController {
  private final SupportService supportService;

  public SupportController(SupportService supportService) {
    this.supportService = supportService;
  }

  @PostMapping("/ask")
  public SupportResponse ask(
      @AuthenticationPrincipal Jwt jwt, @RequestBody @Valid SupportRequest request) {
    return supportService.ask(AuthenticatedActor.from(jwt), request);
  }
}
