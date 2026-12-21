package live.tomato.exception;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class LocationLimitException extends ResponseStatusException {
  private final long retrySeconds;

  public LocationLimitException(long retrySeconds) {
    super(HttpStatus.TOO_MANY_REQUESTS, "Too many location updates");
    this.retrySeconds = retrySeconds;
  }

  @Override
  public HttpHeaders getHeaders() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retrySeconds));
    return headers;
  }
}
