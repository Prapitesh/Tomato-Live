package live.tomato.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class WebhookSignatureVerifier {
  private final SecretKeySpec secret;

  public WebhookSignatureVerifier(@Value("${tomato.webhook}") String key) {
    secret = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
  }

  public boolean isValid(String header, byte[] raw) throws Exception {
    var m = Pattern.compile("t=([0-9]{1,12}),v1=([0-9a-fA-F]{64})").matcher(header);
    if (!m.matches() || Math.abs(Instant.now().getEpochSecond() - Long.parseLong(m.group(1))) > 300)
      return false;
    var mac = Mac.getInstance("HmacSHA256");
    mac.init(secret);
    mac.update((m.group(1) + ".").getBytes(StandardCharsets.US_ASCII));
    return MessageDigest.isEqual(mac.doFinal(raw), HexFormat.of().parseHex(m.group(2)));
  }
}
