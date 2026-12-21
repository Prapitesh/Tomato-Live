package live.tomato.controller;

import live.tomato.dto.PaymentResponse;
import live.tomato.service.PaymentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {
  private final PaymentService paymentService;

  public PaymentController(PaymentService paymentService) {
    this.paymentService = paymentService;
  }

  @PostMapping("/webhook")
  public PaymentResponse processWebhook(
      @RequestHeader("X-Signature") String signature, @RequestBody byte[] rawBody)
      throws Exception {
    return paymentService.processWebhook(signature, rawBody);
  }
}
