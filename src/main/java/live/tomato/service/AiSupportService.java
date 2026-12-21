package live.tomato.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import live.tomato.dto.SupportRequest;
import live.tomato.dto.SupportResponse;
import live.tomato.dto.TrackingResponse;
import live.tomato.enums.DelayReason;
import live.tomato.enums.OrderStatus;
import live.tomato.enums.Role;
import live.tomato.security.AuthenticatedActor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiSupportService {
  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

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
    var normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
    var clientBuilder = builder.baseUrl(normalizedBaseUrl);
    if (apiKey != null && !apiKey.isBlank()) {
      clientBuilder.defaultHeader("Authorization", "Bearer " + apiKey);
    }
    this.client = clientBuilder.build();
    this.objectMapper = objectMapper;
    this.model = model;
    this.orderService = orderService;
    this.trackingService = trackingService;
  }

  public SupportResponse answer(AuthenticatedActor actor, SupportRequest request) {
    if (actor.role() != Role.ADMIN) actor.requireRole(Role.CUSTOMER);
    orderService.getOrder(actor, request.orderId());

    List<Map<String, Object>> messages = new ArrayList<>();
    messages.add(Map.of(
        "role", "system",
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
    messages.add(Map.of(
        "role",
        "user",
        "content",
        "Authorized order ID: " + request.orderId() + "\nCustomer question: " + request.question()));

    TrackingResponse facts = null;
    DelayReason delayReason = null;
    String answer = null;
    boolean factsToolCalled = false;
    boolean delayToolCalled = false;

    try {
      for (int round = 0; round < 4; round++) {
        JsonNode response = client.post()
            .uri("chat/completions")
            .body(chatRequest(messages))
            .retrieve()
            .body(JsonNode.class);

        JsonNode message = response == null ? null : response.path("choices").path(0).path("message");
        if (message == null || message.isMissingNode()) {
          throw new IllegalStateException("AI provider returned no assistant message");
        }

        JsonNode toolCalls = message.path("tool_calls");
        if (!toolCalls.isArray() || toolCalls.isEmpty()) {
          answer = message.path("content").asText("").trim();
          break;
        }

        messages.add(objectMapper.convertValue(message, MAP_TYPE));
        for (JsonNode toolCall : toolCalls) {
          String callId = toolCall.path("id").asText();
          String toolName = toolCall.path("function").path("name").asText();
          JsonNode arguments = parseArguments(toolCall.path("function").path("arguments"));
          UUID requestedOrderId = UUID.fromString(arguments.path("order_id").asText());

          if (!request.orderId().equals(requestedOrderId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Support tool cannot access another order");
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
            toolResult = Map.of(
                "delay_reason", delayReason,
                "evidence", delayEvidence(facts, delayReason),
                "order_facts", facts);
          } else {
            throw new IllegalStateException("Unsupported support tool requested");
          }

          messages.add(Map.of(
              "role", "tool",
              "tool_call_id", callId,
              "content", objectMapper.writeValueAsString(toolResult)));
        }
      }
    } catch (ResponseStatusException ex) {
      throw ex;
    } catch (RestClientException ex) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "AI support is temporarily unavailable");
    } catch (Exception ex) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI support could not complete the request");
    }

    if (!factsToolCalled) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI assistant did not retrieve order facts");
    }
    boolean asksAboutDelay = request.question().toLowerCase(java.util.Locale.ROOT)
        .matches("(?s).*(why|late|delay).*");
    if (asksAboutDelay && !delayToolCalled) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI assistant did not classify the delay");
    }
    if (facts == null) facts = trackingService.getSnapshot(request.orderId());
    if (delayReason == null) delayReason = classifyDelay(facts);
    if (answer == null || answer.isBlank()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_GATEWAY, "AI support did not return a grounded answer");
    }
    return new SupportResponse(answer, delayReason, facts);
  }

  private Map<String, Object> chatRequest(List<Map<String, Object>> messages) {
    Map<String, Object> getFacts = Map.of(
        "type", "function",
        "function", Map.of(
            "name", "get_order_facts",
            "description", "Read the authorized order's real status, payment state, rider location and ETA from the database.",
            "parameters", orderIdSchema()));
    Map<String, Object> classify = Map.of(
        "type", "function",
        "function", Map.of(
            "name", "classify_delay",
            "description", "Classify the reason for a possible order delay using current database facts.",
            "parameters", orderIdSchema()));
    return Map.of(
        "model", model,
        "temperature", 0,
        "stream", false,
        "messages", messages,
        "tools", List.of(getFacts, classify),
        "tool_choice", "auto");
  }

  private Map<String, Object> orderIdSchema() {
    return Map.of(
        "type", "object",
        "properties", Map.of(
            "order_id", Map.of("type", "string", "description", "The authorized order UUID")),
        "required", List.of("order_id"),
        "additionalProperties", false);
  }

  private JsonNode parseArguments(JsonNode arguments) throws Exception {
    if (arguments.isTextual()) return objectMapper.readTree(arguments.asText());
    if (arguments.isObject()) return arguments;
    throw new IllegalArgumentException("Invalid support tool arguments");
  }

  private DelayReason classifyDelay(TrackingResponse facts) {
    return switch (facts.status()) {
      case PLACED -> facts.paid()
          ? DelayReason.AWAITING_RESTAURANT
          : DelayReason.AWAITING_PAYMENT;
      case ACCEPTED -> facts.stageSeconds() > 1200
          ? DelayReason.LONG_PREPARATION
          : DelayReason.PREPARING;
      case READY, PICKED_UP -> {
        if (facts.riderId() == null) yield DelayReason.AWAITING_RIDER;
        if (!Boolean.TRUE.equals(facts.online())) yield DelayReason.RIDER_OFFLINE;
        yield facts.stageSeconds() > 1800
            ? DelayReason.LONG_STAGE
            : DelayReason.NO_CONFIRMED_DELAY;
      }
      case DELIVERED, CANCELLED -> DelayReason.FINISHED;
    };
  }

  private String delayEvidence(TrackingResponse facts, DelayReason reason) {
    return switch (reason) {
      case AWAITING_PAYMENT -> "The order has not been marked as paid.";
      case AWAITING_RESTAURANT -> "Payment is confirmed; the restaurant has not accepted the order.";
      case LONG_PREPARATION -> "The order has remained in preparation for more than 20 minutes.";
      case PREPARING -> "The order is in the restaurant preparation stage.";
      case AWAITING_RIDER -> "The order is ready but no rider is assigned.";
      case RIDER_OFFLINE -> "The assigned rider has not sent a location within 60 seconds.";
      case LONG_STAGE -> "The order has remained in its current delivery stage for more than 30 minutes.";
      case NO_CONFIRMED_DELAY -> "The latest rider location is fresh; no delay cause is confirmed.";
      case FINISHED -> "The order is already delivered or cancelled.";
    };
  }
}
