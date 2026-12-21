package live.tomato.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Locale;
import live.tomato.enums.Role;

@Converter
public class RoleConverter implements AttributeConverter<Role, String> {
  @Override
  public String convertToDatabaseColumn(Role role) {
    return role == null ? null : role.claim();
  }

  @Override
  public Role convertToEntityAttribute(String value) {
    return value == null ? null : Role.valueOf(value.toUpperCase(Locale.ROOT));
  }
}
