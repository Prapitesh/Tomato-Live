package live.tomato;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import live.tomato.config.SecurityConfig;
import live.tomato.controller.PaymentController;
import live.tomato.dto.PaymentResponse;
import live.tomato.exception.LocationLimitException;
import live.tomato.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(controllers = PaymentController.class,
    properties = "tomato.jwt=test-only-signing-key-for-mvc-slice-12345")
@Import(SecurityConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class ApiLoggingTest {
  @Autowired MockMvc mvc;
  @MockitoBean PaymentService service;

  private MockHttpServletRequestBuilder payment() {
    return post("/api/payments/webhook")
        .contentType("application/json")
        .content("{\"private\":\"body-secret\"}");
  }

  @Test
  void logsSecurityRejectionBeforeController(CapturedOutput output) throws Exception {
    var response = mvc.perform(get("/api/orders/private-id?token=query-secret")
            .header("Authorization", "Bearer token-secret"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Authentication required"))
        .andReturn().getResponse();
    String id = response.getHeader("X-Request-Id");
    assertThat(id).isNotBlank();
    assertThat(output.getAll()).contains("WARN", "status=401", "requestId=" + id)
        .doesNotContain("token-secret", "query-secret", "private-id");
  }

  @Test
  void missingSignatureIsActionable() throws Exception {
    mvc.perform(payment()).andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Missing required header X-Signature"));
  }

  @Test
  void webhookLogsOutcomeWithoutInputs(CapturedOutput output) throws Exception {
    when(service.processWebhook(anyString(), any()))
        .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid signature or timestamp"))
        .thenReturn(new PaymentResponse(true));
    mvc.perform(payment().header("X-Signature", "signature-secret"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Invalid signature or timestamp"));
    mvc.perform(payment().header("X-Signature", "signature-secret"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(true));
    assertThat(output.getAll()).contains("POST /api/payments/webhook status=200 durationMs=",
        "reason=Invalid signature or timestamp").doesNotContain("signature-secret", "body-secret");
  }

  @Test
  void preservesRetryHeaderAndSanitizesFailures(CapturedOutput output) throws Exception {
    when(service.processWebhook(anyString(), any())).thenThrow(new LocationLimitException(5))
        .thenThrow(new IllegalStateException("private-message"));
    mvc.perform(payment().header("X-Signature", "test"))
        .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "5"));
    mvc.perform(payment().header("X-Signature", "test"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.error").value("Internal error"));
    assertThat(output.getAll()).contains("ERROR", "status=500", "IllegalStateException")
        .doesNotContain("private-message");
  }
}
