package live.tomato.service;

import live.tomato.dto.SupportRequest;
import live.tomato.dto.SupportResponse;
import live.tomato.security.AuthenticatedActor;
import org.springframework.stereotype.Service;

@Service
public class SupportService {
  private final AiSupportService aiSupportService;

  public SupportService(AiSupportService aiSupportService) {
    this.aiSupportService = aiSupportService;
  }

  public SupportResponse ask(AuthenticatedActor actor, SupportRequest request) {
    return aiSupportService.answer(actor, request);
  }
}
