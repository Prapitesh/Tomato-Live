package live.tomato.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import live.tomato.converter.RoleConverter;
import live.tomato.enums.Role;

@Entity
@Table(name = "actors")
public class Actor {
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  @Column(name = "id")
  private UUID id;

  @Convert(converter = RoleConverter.class)
  @Column(name = "role")
  private Role role;

  @Column(name = "lat")
  private double lat;

  @Column(name = "lng")
  private double lng;

  @Column(name = "capacity")
  private int capacity;

  protected Actor() {}

  public Actor(Role role, double lat, double lng, int capacity) {
    this.role = role;
    this.lat = lat;
    this.lng = lng;
    this.capacity = capacity;
  }

  public UUID getId() {
    return id;
  }

  public Role getRole() {
    return role;
  }

  public double getLat() {
    return lat;
  }

  public double getLng() {
    return lng;
  }

  public int getCapacity() {
    return capacity;
  }
}
