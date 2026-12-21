package live.tomato.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import live.tomato.entity.Actor;
import live.tomato.enums.Role;
import live.tomato.repository.ActorRepository;
import live.tomato.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AdminBootstrapServiceTest {
  private static final String SECRET = "test-bootstrap-secret-with-at-least-32-bytes";
  @Mock private ActorRepository actorRepository;
  @Mock private JwtTokenProvider tokenProvider;
  private AdminBootstrapService service;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    service = new AdminBootstrapService(actorRepository, tokenProvider, SECRET);
  }

  @Test
  void provisionsOnlyFirstAdminAfterTakingDatabaseLock() {
    when(actorRepository.adminExists()).thenReturn(false);
    when(actorRepository.saveAndFlush(any(Actor.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(tokenProvider.issue(null, Role.ADMIN)).thenReturn("admin-jwt");

    var result = service.createFirstAdmin(SECRET);

    assertEquals("admin-jwt", result.token());
    verify(actorRepository).lockAdminBootstrap();
    verify(actorRepository).adminExists();
    verify(actorRepository).saveAndFlush(any(Actor.class));
    verify(tokenProvider).issue(null, Role.ADMIN);
  }

  @Test
  void rejectsWrongSecretBeforeTouchingDatabase() {
    var error =
        assertThrows(
            ResponseStatusException.class, () -> service.createFirstAdmin("incorrect-secret"));

    assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
    verify(actorRepository, never()).lockAdminBootstrap();
    verify(actorRepository, never()).saveAndFlush(any(Actor.class));
  }

  @Test
  void refusesToCreateASecondAdmin() {
    when(actorRepository.adminExists()).thenReturn(true);

    var error = assertThrows(ResponseStatusException.class, () -> service.createFirstAdmin(SECRET));

    assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    verify(actorRepository).lockAdminBootstrap();
    verify(actorRepository).adminExists();
    verify(actorRepository, never()).saveAndFlush(any(Actor.class));
  }

  @Test
  void refusesWeakConfiguredSecret() {
    var weakService = new AdminBootstrapService(actorRepository, tokenProvider, "too-short");

    var error =
        assertThrows(
            ResponseStatusException.class, () -> weakService.createFirstAdmin("too-short"));

    assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
    verify(actorRepository, never()).lockAdminBootstrap();
  }
}
