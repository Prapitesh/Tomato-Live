package live.tomato.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import live.tomato.config.ApiRequestLogFilter;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {
  @ExceptionHandler(AsyncRequestNotUsableException.class)
  void disconnected(AsyncRequestNotUsableException e) {
    // The client has disconnected; the response cannot be written again.
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<?> handle(Exception e, HttpServletRequest request, HttpServletResponse response) {
    if (response.isCommitted()) return null;
    String reason = e.getClass().getSimpleName();
    if (e instanceof ErrorResponse error) {
      String message = "Invalid request";
      if (e instanceof MissingRequestHeaderException missing) {
        message = "Missing required header " + missing.getHeaderName();
        reason = message;
      } else if (e instanceof ResponseStatusException status && status.getReason() != null) {
        message = status.getReason();
        // Framework subclasses can include submitted values in their messages.
        if (e.getClass() == ResponseStatusException.class || e instanceof LocationLimitException) {
          reason = message;
        }
      }
      request.setAttribute(ApiRequestLogFilter.REASON, reason);
      return ResponseEntity.status(error.getStatusCode())
          .headers(error.getHeaders())
          .body(Map.of("error", message));
    }
    request.setAttribute(ApiRequestLogFilter.REASON, reason);
    return ResponseEntity.internalServerError().body(Map.of("error", "Internal error"));
  }
}
