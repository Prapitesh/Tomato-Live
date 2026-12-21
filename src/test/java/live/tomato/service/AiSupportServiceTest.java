package live.tomato.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.util.UUID;
import live.tomato.dto.SupportRequest;
import live.tomato.dto.TrackingResponse;
import live.tomato.enums.OrderStatus;
import live.tomato.enums.Role;
import live.tomato.security.AuthenticatedActor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class AiSupportServiceTest {
  private final UUID id = UUID.randomUUID();
  private final AuthenticatedActor actor = new AuthenticatedActor(UUID.randomUUID(), Role.CUSTOMER);
  private final TrackingService tracking = mock(TrackingService.class);
  private final SupportRequest request = new SupportRequest(id, "Where is my order?");
  private MockRestServiceServer server;
  private AiSupportService service;
  private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/openai/";

  @BeforeEach
  void setUp() {
    configure(BASE);
  }

  @ParameterizedTest
  @ValueSource(strings = {"localhost", "127.0.0.1"})
  void localOllamaUsesVersionedPath(String host) {
    String base = "http://" + host + ":11434";
    configure(base);
    server
        .expect(org.springframework.test.web.client.ExpectedCount.twice(), requestTo(base + "/v1/chat/completions"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertThrows(ResponseStatusException.class, () -> service.answer(actor, request));
    server.verify();
  }

  private void configure(String base) {
    var builder = RestClient.builder();
    service =
        new AiSupportService(
            builder,
            new ObjectMapper().findAndRegisterModules(),
            base,
            "test-model",
            "fixture",
            mock(OrderService.class),
            tracking);
    server = MockRestServiceServer.bindTo(builder).build();
    // Bind the test transport after production has set its timeout factory.
    org.springframework.test.util.ReflectionTestUtils.setField(service, "client", builder.build());
  }

  @Test
  void preservesPathAndUsesAuthorizedFacts() {
    when(tracking.getSnapshot(id))
        .thenReturn(
            new TrackingResponse(
                id, OrderStatus.PLACED, false, null, null, null, null, null, 0, null));
    server
        .expect(requestTo(BASE + "chat/completions"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer fixture"))
        .andExpect(jsonPath("$.model").value("test-model"))
        .andExpect(jsonPath("$.messages[1].role").value("user"))
        .andExpect(jsonPath("$.tools[0].function.name").value("get_order_facts"))
        .andRespond(
            withSuccess(
                """
{"choices":[{"message":{"role":"assistant","content":"DELIVERED in 3 minutes","tool_calls":[{"id":"one","type":"function",
"function":{"name":"get_order_facts","arguments":{"order_id":"%s"}}}]}}]}
"""
                    .formatted(id),
                MediaType.APPLICATION_JSON));
    var result = service.answer(actor, request);
    assertEquals(OrderStatus.PLACED, result.facts().status());
    assertTrue(result.answer().contains("PLACED"));
    assertTrue(result.answer().contains("ETA is unavailable"));
    assertFalse(result.answer().contains("DELIVERED"));
    server.verify();
  }

  @Test
  void retriesTransientUnavailableAndReturnsVerifiedFacts() {
    when(tracking.getSnapshot(id))
        .thenReturn(new TrackingResponse(
            id, OrderStatus.PLACED, false, null, null, null, null, null, 0, null));
    server.expect(requestTo(BASE + "chat/completions"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    server.expect(requestTo(BASE + "chat/completions"))
        .andRespond(withSuccess("""
            {"choices":[{"message":{"role":"assistant","tool_calls":[
            {"id":"one","type":"function","function":{
            "name":"get_order_facts","arguments":{"order_id":"%s"}}}]}}]}
            """.formatted(id), MediaType.APPLICATION_JSON));
    assertEquals(OrderStatus.PLACED, service.answer(actor, request).facts().status());
    server.verify();
  }

  @Test
  void persistentUnavailableStopsAfterOneRetry() {
    server.expect(org.springframework.test.web.client.ExpectedCount.twice(),
            requestTo(BASE + "chat/completions"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
        assertThrows(ResponseStatusException.class, () -> service.answer(actor, request))
            .getStatusCode());
    server.verify();
  }

  @Test
  void delayToolProducesEvidenceWithoutTrustingModelText() {
    when(tracking.getSnapshot(id))
        .thenReturn(new TrackingResponse(
            id, OrderStatus.PLACED, false, null, null, null, null, null, 0, null));
    server.expect(requestTo(BASE + "chat/completions"))
        .andRespond(withSuccess("""
            {"choices":[{"message":{"role":"assistant","content":"traffic jam",
            "tool_calls":[{"id":"one","type":"function","function":{
            "name":"classify_delay","arguments":{"order_id":"%s"}}}]}}]}
            """.formatted(id), MediaType.APPLICATION_JSON));
    var result = service.answer(actor, new SupportRequest(id, "Why is it late?"));
    assertEquals(live.tomato.enums.DelayReason.AWAITING_PAYMENT, result.delayReason());
    assertTrue(result.answer().contains("has not been marked as paid"));
    assertFalse(result.answer().contains("traffic jam"));
    server.verify();
  }

  @Test
  void rejectsModelToolRequestForDifferentOrder() {
    server.expect(requestTo(BASE + "chat/completions"))
        .andRespond(withSuccess("""
            {"choices":[{"message":{"role":"assistant","tool_calls":[
            {"id":"one","type":"function","function":{
            "name":"get_order_facts","arguments":{"order_id":"%s"}}}]}}]}
            """.formatted(UUID.randomUUID()), MediaType.APPLICATION_JSON));
    assertEquals(HttpStatus.FORBIDDEN,
        assertThrows(ResponseStatusException.class, () -> service.answer(actor, request))
            .getStatusCode());
    server.verify();
  }

  @ParameterizedTest
  @CsvSource({"401,503", "403,503", "429,429", "500,503", "504,504"})
  void providerErrorsAreSanitized(int upstream, int expected) {
    server
        .expect(requestTo(BASE + "chat/completions"))
        .andRespond(withStatus(HttpStatus.valueOf(upstream)).body("private provider response"));
    var error = assertThrows(ResponseStatusException.class, () -> service.answer(actor, request));
    assertEquals(expected, error.getStatusCode().value());
    assertFalse(error.getReason().contains("private"));
    server.verify();
  }

  @Test
  void timeoutReturnsGatewayTimeout() {
    server
        .expect(requestTo(BASE + "chat/completions"))
        .andRespond(withException(new SocketTimeoutException()));
    assertEquals(
        504,
        assertThrows(ResponseStatusException.class, () -> service.answer(actor, request))
            .getStatusCode()
            .value());
  }
}
