package live.tomato.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import live.tomato.dto.SupportRequest;
import live.tomato.dto.SupportResponse;
import live.tomato.dto.TrackingResponse;
import live.tomato.enums.DelayReason;
import live.tomato.enums.Role;
import live.tomato.security.AuthenticatedActor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiSupportService {
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

  private static final Logger log = LoggerFactory.getLogger(AiSupportService.class);
  private final URI endpoint;
  private final RestClient client;
  private final ObjectMapper objectMapper;
  private final String model;
  private final OrderService orderService;
  private final TrackingService trackingService;

  public AiSupportService(
      RestClient.Builder builder,
      ObjectMapper objectMapper,
      @Value("${tomato.ai.base-url}") String baseUrl,
      @Value("${tomato.ai.model}") String model,
      @Value("${tomato.ai.api-key:}") String apiKey,
      OrderService orderService,
      TrackingService trackingService) {
    String base = baseUrl.strip();
    URI root = URI.create(base.endsWith("/") ? base : base + "/");
    if (root.getHost() == null
        || root.getRawQuery() != null
        || root.getRawFragment() != null
        || root.getUserInfo() != null) {
      throw new IllegalArgumentException("Invalid AI base URL");
    }
    // A bare local Ollama host exposes its compatible API under /v1/.
    boolean localOllama =
        ("localhost".equalsIgnoreCase(root.getHost()) || "127.0.0.1".equals(root.getHost()))
            && root.getPort() == 11434;
    if (localOllama && "/".equals(root.getPath())) {
      root = root.resolve("v1/");
    }
    endpoint = root.resolve("chat/completions");
    var http = new SimpleClientHttpRequestFactory();
    http.setConnectTimeout(5000);
    // A CPU-only local model can take more than 20 seconds to load on first use.
    http.setReadTimeout(localOllama ? 90_000 : 20_000);
    var clientBuilder = builder.requestFactory(http);
    if (apiKey != null && !apiKey.isBlank()) {
      clientBuilder.defaultHeader("Authorization", "Bearer " + apiKey.strip());
    }
    this.client = clientBuilder.build();
    this.objectMapper = objectMapper;
    this.model = model.strip();
    boolean gemini = "generativelanguage.googleapis.com".equalsIgnoreCase(endpoint.getHost());
    log.info(
        "Support configuration: gemini={} expectedPath={} model={} credentialsConfigured={}",
        gemini,
        "/v1beta/openai/chat/completions".equals(endpoint.getPath()),
        this.model.matches("gemini-[a-z0-9.-]{1,50}") ? this.model : "other",
        apiKey != null && !apiKey.isBlank());
    this.orderService = orderService;
    this.trackingService = trackingService;
  }

  public SupportResponse answer(AuthenticatedActor actor, SupportRequest request) {
    if (actor.role() != Role.ADMIN) actor.requireRole(Role.CUSTOMER);
    orderService.getOrder(actor, request.orderId());

    List<Map<String, Object>> messages = new ArrayList<>();
    messages.add(
        Map.of(
            "role",
            "system",
            "content",
            """
            You are Tomato Live's customer support assistant.
            You MUST retrieve facts by calling the available tools before answering.
            Use get_order_facts for order status, rider location and ETA.
            Use classify_delay when the customer asks why an order is late or delayed.
            Never invent a status, location, payment result, delay cause or ETA.
            Only state facts returned by tools. If a fact is missing, say it is unavailable.
            Keep the answer concise and understandable to a customer.
            """));
    messages.add(
        Map.of(
            "role",
            "user",
            "content",
            "Authorized order ID: "
                + request.orderId()
                + "\nCustomer question: "
                + request.question()));

    TrackingResponse facts = null;
    DelayReason delayReason = null;
    boolean asksAboutDelay =
        request.question().toLowerCase(java.util.Locale.ROOT).matches("(?s).*(why|late|delay).*");
    boolean factsToolCalled = false;
    boolean delayToolCalled = false;

    try {
      for (int round = 0; round < 4; round++) {
        JsonNode response = requestChat(messages);

        JsonNode message =
            response == null ? null : response.path("choices").path(0).path("message");
        if (message == null || message.isMissingNode()) {
          throw new IllegalStateException("AI provider returned no assistant message");
        }

        JsonNode toolCalls = message.path("tool_calls");
        if (!toolCalls.isArray() || toolCalls.isEmpty()) {
          break;
        }

        messages.add(objectMapper.convertValue(message, MAP_TYPE));
        for (JsonNode toolCall : toolCalls) {
          String callId = toolCall.path("id").asText();
          String toolName = toolCall.path("function").path("name").asText();
          JsonNode arguments = parseArguments(toolCall.path("function").path("arguments"));
          UUID requestedOrderId = UUID.fromString(arguments.path("order_id").asText());

          if (!request.orderId().equals(requestedOrderId)) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN, "Support tool cannot access another order");
          }
          orderService.getOrder(actor, requestedOrderId);

          Object toolResult;
          if ("get_order_facts".equals(toolName)) {
            factsToolCalled = true;
            facts = trackingService.getSnapshot(requestedOrderId);
            toolResult = facts;
          } else if ("classify_delay".equals(toolName)) {
            factsToolCalled = true;
            delayToolCalled = true;
            facts = trackingService.getSnapshot(requestedOrderId);
            delayReason = classifyDelay(facts);
            toolResult =
                Map.of(
                    "delay_reason", delayReason,
                    "evidence", delayEvidence(facts, delayReason),
                    "order_facts", facts);
          } else {
            throw new IllegalStateException("Unsupported support tool requested");
          }

          messages.add(
              Map.of(
                  "role",
                  "tool",
                  "tool_call_id",
                  callId,
                  "content",
                  objectMapper.writeValueAsString(toolResult)));
        }
        if (factsToolCalled && (!asksAboutDelay || delayToolCalled)) break;
      }
    } catch (ResponseStatusException ex) {
      throw ex;
    } catch (RestClientResponseException ex) {
      int status = ex.getStatusCode().value();
      log.warn("Support provider HTTP {} category={}", status, providerCategory(ex));
      if (status == 429) {
        throw new ResponseStatusException(
            HttpStatus.TOO_MANY_REQUESTS, "AI support quota reached. Please try again later.");
      }
      if (status == 408 || status == 504) {
        throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "AI support timed out");
      }
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "AI support is temporarily unavailable");
    } catch (ResourceAccessException ex) {
      Throwable cause = ex.getMostSpecificCause();
      log.warn("Support provider transport failure type={}", cause.getClass().getSimpleName());
      if (cause instanceof java.net.SocketTimeoutException) {
        throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "AI support timed out");
      }
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "AI support is unreachable");
    } catch (RestClientException ex) {
      log.warn("Support response decoding failed type={}", ex.getClass().getSimpleName());
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "AI support is temporarily unavailable");
    } catch (Exception ex) {
      log.warn("Support tool processing failed type={}", ex.getClass().getSimpleName());
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI support could not complete the request");
    }

    if (!factsToolCalled) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI assistant did not retrieve order facts");
    }
    if (asksAboutDelay && !delayToolCalled) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI assistant did not classify the delay");
    }
    if (facts == null) facts = trackingService.getSnapshot(request.orderId());
    if (delayReason == null) delayReason = classifyDelay(facts);
    // The model selects the tools. Render factual fields ourselves so no generated
    // text can contradict the status, payment, location or ETA returned by a tool.
    return new SupportResponse(groundedAnswer(facts, delayReason, asksAboutDelay), delayReason, facts);
  }

  private String groundedAnswer(TrackingResponse facts, DelayReason reason, boolean asksAboutDelay) {
    var answer = new StringBuilder("Your order status is ").append(facts.status()).append(". ");
    if (asksAboutDelay) answer.append(delayEvidence(facts, reason)).append(" ");
    if (facts.riderId() == null) {
      answer.append("No rider is assigned. ");
    } else if (Boolean.TRUE.equals(facts.online()) && facts.lat() != null && facts.lng() != null) {
      answer.append("Rider location: ").append(facts.lat()).append(", ").append(facts.lng()).append(". ");
    } else {
      answer.append("A current rider location is unavailable. ");
    }
    if (facts.etaMinutes() == null) {
      answer.append("ETA is unavailable.");
    } else {
      answer.append("Estimated time remaining: ").append(facts.etaMinutes()).append(" minutes.");
    }
    return answer.toString();
  }

  // Tool selection is a read-only provider operation. Retry one explicit transient
  // gateway/unavailable response; never retry rate limits, authentication or timeouts.
  private JsonNode requestChat(List<Map<String, Object>> messages) {
    try {
      return client.post().uri(endpoint).body(chatRequest(messages)).retrieve().body(JsonNode.class);
    } catch (RestClientResponseException ex) {
      int status = ex.getStatusCode().value();
      if (status != 502 && status != 503) throw ex;
      log.warn("Support provider HTTP {}; retrying once", status);
      try {
        Thread.sleep(400);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw ex;
      }
      return client.post().uri(endpoint).body(chatRequest(messages)).retrieve().body(JsonNode.class);
    }
  }

  // Only output known categories. Provider bodies can echo credentials or customer prompts.
  private String providerCategory(RestClientResponseException ex) {
    String body = ex.getResponseBodyAsString().toLowerCase(java.util.Locale.ROOT);
    if (body.contains("api_key_invalid") || body.contains("api key not valid"))
      return "invalid_key";
    if (body.contains("leaked") || body.contains("api_key_blocked")) return "blocked_key";
    if (body.contains("api_key_expired")) return "expired_key";
    if (body.contains("limit: 0")) return "zero_quota";
    if (body.contains("quota") || body.contains("resource_exhausted")) return "quota";
    if (body.contains("not found") && body.contains("model")) return "model_not_found";
    if (body.contains("tool_choice") || body.contains("function calling"))
      return "tool_configuration";
    if (body.contains("additionalproperties")) return "tool_schema";
    if (body.contains("thought_signature") || body.contains("thought signature"))
      return "thought_signature";
    if (body.contains("permission_denied")) return "permission_denied";
    if (body.contains("invalid_argument")) return "invalid_argument";
    if (body.contains("overloaded")) return "overloaded";
    return "unclassified";
  }

  private Map<String, Object> chatRequest(List<Map<String, Object>> messages) {
    Map<String, Object> getFacts =
        Map.of(
            "type",
            "function",
            "function",
            Map.of(
                "name",
                "get_order_facts",
                "description",
                "Read the authorized order's real status, payment state, rider location and ETA"
                    + " from the database.",
                "parameters",
                orderIdSchema()));
    Map<String, Object> classify =
        Map.of(
            "type",
            "function",
            "function",
            Map.of(
                "name", "classify_delay",
                "description",
                    "Classify the reason for a possible order delay using current database facts.",
                "parameters", orderIdSchema()));
    return Map.of(
        "model",
        model,
        "temperature",
        0,
        "stream",
        false,
        "messages",
        messages,
        "tools",
        List.of(getFacts, classify),
        "tool_choice",
        "auto");
  }

  private Map<String, Object> orderIdSchema() {
    return Map.of(
        "type",
        "object",
        "properties",
        Map.of("order_id", Map.of("type", "string", "description", "The authorized order UUID")),
        "required",
        List.of("order_id"),
        "additionalProperties",
        false);
  }

  private JsonNode parseArguments(JsonNode arguments) throws Exception {
    if (arguments.isTextual()) return objectMapper.readTree(arguments.asText());
    if (arguments.isObject()) return arguments;
    throw new IllegalArgumentException("Invalid support tool arguments");
  }

  private DelayReason classifyDelay(TrackingResponse facts) {
    return switch (facts.status()) {
      case PLACED -> facts.paid() ? DelayReason.AWAITING_RESTAURANT : DelayReason.AWAITING_PAYMENT;
      case ACCEPTED ->
          facts.stageSeconds() > 1200 ? DelayReason.LONG_PREPARATION : DelayReason.PREPARING;
      case READY, PICKED_UP -> {
        if (facts.riderId() == null) yield DelayReason.AWAITING_RIDER;
        if (!Boolean.TRUE.equals(facts.online())) yield DelayReason.RIDER_OFFLINE;
        yield facts.stageSeconds() > 1800 ? DelayReason.LONG_STAGE : DelayReason.NO_CONFIRMED_DELAY;
      }
      case DELIVERED, CANCELLED -> DelayReason.FINISHED;
    };
  }

  private String delayEvidence(TrackingResponse facts, DelayReason reason) {
    return switch (reason) {
      case AWAITING_PAYMENT -> "The order has not been marked as paid.";
      case AWAITING_RESTAURANT ->
          "Payment is confirmed; the restaurant has not accepted the order.";
      case LONG_PREPARATION -> "The order has remained in preparation for more than 20 minutes.";
      case PREPARING -> "The order is in the restaurant preparation stage.";
      case AWAITING_RIDER -> "The order is ready but no rider is assigned.";
      case RIDER_OFFLINE -> "The assigned rider has not sent a location within 60 seconds.";
      case LONG_STAGE ->
          "The order has remained in its current delivery stage for more than 30 minutes.";
      case NO_CONFIRMED_DELAY -> "The latest rider location is fresh; no delay cause is confirmed.";
      case FINISHED -> "The order is already delivered or cancelled.";
    };
  }
}
