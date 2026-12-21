package live.tomato.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

@Component
@Order(SecurityProperties.DEFAULT_FILTER_ORDER - 1)
public class ApiRequestLogFilter extends OncePerRequestFilter {
  private static final Logger log = LoggerFactory.getLogger(ApiRequestLogFilter.class);
  public static final String REASON = ApiRequestLogFilter.class.getName() + ".reason";

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    long start = System.nanoTime();
    String id = UUID.randomUUID().toString();
    response.setHeader("X-Request-Id", id);
    try (var ignored = MDC.putCloseable("requestId", id)) {
      boolean completed = false;
      try {
        chain.doFilter(request, response);
        completed = true;
      } finally {
        int status = completed || response.isCommitted() ? response.getStatus() : 500;
        // Security can reject a request before MVC selects a route. Never log raw URLs.
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        // Successful location pings and inbox polls dominate traffic. Keep them at DEBUG,
        // while every warning/error and other successful route remains visible at INFO.
        boolean highFrequency = "/api/riders/{id}/location".equals(route)
            || "/api/riders/{id}/offers".equals(route);
        var event = status >= 500 ? log.atError() : status >= 400 ? log.atWarn()
            : highFrequency ? log.atDebug() : log.atInfo();
        Object reason = request.getAttribute(REASON);
        if (reason == null && status == 401) reason = "Authentication required";
        if (reason == null && status == 403) reason = "Access denied";
        event.log(
            "{} {} status={} durationMs={} requestId={}{}{}",
            request.getMethod(),
            route == null ? "/api/**" : route,
            status,
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start),
            id,
            request.isAsyncStarted() ? " asyncStarted" : "",
            reason == null ? "" : " reason=" + reason);
      }
    }
  }
}
