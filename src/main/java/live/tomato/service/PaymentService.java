package live.tomato.service;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import live.tomato.dto.PaymentData;
import live.tomato.dto.PaymentEvent;
import live.tomato.dto.PaymentResponse;
import live.tomato.repository.PaymentRepository;
import live.tomato.security.WebhookSignatureVerifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentService {
  private final PaymentRepository paymentRepository;
  private final ObjectMapper objectMapper;
  private final WebhookSignatureVerifier verifier;

  public PaymentService(
      PaymentRepository paymentRepository,
      ObjectMapper objectMapper,
      WebhookSignatureVerifier verifier) {
    this.paymentRepository = paymentRepository;
    this.objectMapper = objectMapper;
    this.verifier = verifier;
  }

  @Transactional
  public PaymentResponse processWebhook(String signature, byte[] rawBody) throws Exception {
    if (!verifier.isValid(signature, rawBody))
      throw new ResponseStatusException(UNAUTHORIZED, "Invalid signature or timestamp");
    PaymentEvent event;
    try {
      event =
          objectMapper
              .readerFor(PaymentEvent.class)
              .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
              .readValue(rawBody);
    } catch (java.io.IOException ex) {
      throw new ResponseStatusException(BAD_REQUEST, "Invalid payment");
    }
    if (event == null
        || !"payment.succeeded".equals(event.type())
        || event.id() == null
        || event.id().isBlank()
        || event.id().length() > 128
        || event.data() == null
        || event.data().amount() == null
        || event.data().orderId() == null)
      throw new ResponseStatusException(BAD_REQUEST, "Invalid payment");
    PaymentData data = event.data();

    // Lock the eligible order, insert the unique event, and mark paid atomically.
    if (paymentRepository.recordAndMarkPaid(event.id(), data.orderId(), data.amount()) != 1)
      throw new ResponseStatusException(CONFLICT, "Duplicate event or order mismatch");
    return new PaymentResponse(true);
  }
}
