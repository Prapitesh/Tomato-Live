package live.tomato.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class GlobalExceptionHandlerTest {
  @Test
  void committedResponseIsNotWrittenAgain() {
    var response = mock(HttpServletResponse.class);
    when(response.isCommitted()).thenReturn(true);
    assertNull(
        new GlobalExceptionHandler()
            .handle(new IllegalStateException(), mock(HttpServletRequest.class), response));
  }

  @Test
  void conflictPreservesStatus() {
    var response = mock(HttpServletResponse.class);
    assertEquals(
        HttpStatus.CONFLICT,
        new GlobalExceptionHandler()
            .handle(
                new ResponseStatusException(HttpStatus.CONFLICT, "Conflict"),
                mock(HttpServletRequest.class),
                response)
            .getStatusCode());
  }
}
