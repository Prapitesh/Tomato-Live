package live.tomato.exception;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {
  @ExceptionHandler(
      org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
  void disconnected(
      org.springframework.web.context.request.async.AsyncRequestNotUsableException e) {
    // The client has disconnected; the response cannot be written again.
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<?> handle(Exception e, jakarta.servlet.http.HttpServletResponse response) {
    if (response.isCommitted()) return null;
    if (e instanceof ResponseStatusException r)
      return ResponseEntity.status(r.getStatusCode())
          .headers(r.getHeaders())
          .body(Map.of("error", String.valueOf(r.getReason())));
    if (e instanceof ErrorResponse r)
      return ResponseEntity.status(r.getStatusCode()).body(Map.of("error", "Invalid request"));
    org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class).error("Request failed", e);
    return ResponseEntity.internalServerError().body(Map.of("error", "Internal error"));
  }
}
