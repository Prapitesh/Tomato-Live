package live.tomato.exception;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class GlobalExceptionHandlerTest {
  @Test void committedResponseIsNotWrittenAgain() {
    var response = mock(HttpServletResponse.class);
    when(response.isCommitted()).thenReturn(true);
    assertNull(new GlobalExceptionHandler().handle(new IllegalStateException(), response));
  }
  @Test void conflictPreservesStatus() {
    var response = mock(HttpServletResponse.class);
    assertEquals(HttpStatus.CONFLICT, new GlobalExceptionHandler().handle(
        new ResponseStatusException(HttpStatus.CONFLICT, "Conflict"), response).getStatusCode());
  }
}
