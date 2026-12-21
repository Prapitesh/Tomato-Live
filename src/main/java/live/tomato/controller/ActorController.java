package live.tomato.controller;

import jakarta.validation.Valid;
import live.tomato.dto.ActorsResponse;
import live.tomato.dto.CreateActorsRequest;
import live.tomato.service.ActorService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval")
@ConditionalOnProperty(name = "tomato.eval", havingValue = "true")
public class ActorController {
  private final ActorService actorService;

  public ActorController(ActorService actorService) {
    this.actorService = actorService;
  }

  @PostMapping("/actors")
  public ActorsResponse createActors(@Valid @RequestBody CreateActorsRequest request) {
    return actorService.createActors(request);
  }
}
