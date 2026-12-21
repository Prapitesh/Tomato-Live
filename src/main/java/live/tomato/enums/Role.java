package live.tomato.enums;

import java.util.Locale;

public enum Role {
  CUSTOMER,
  RESTAURANT,
  RIDER,
  ADMIN;

  public String claim() {
    return name().toLowerCase(Locale.ROOT);
  }
}
