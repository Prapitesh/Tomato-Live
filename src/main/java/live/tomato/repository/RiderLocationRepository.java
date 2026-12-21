package live.tomato.repository;

import java.util.UUID;
import live.tomato.entity.RiderLocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RiderLocationRepository extends JpaRepository<RiderLocation, UUID> {

  @Modifying
  @Query(
      value =
          """
          insert into rider_locations(rider_id,lat,lng) values(:riderId,:lat,:lng)
          on conflict(rider_id) do update set lat=excluded.lat,lng=excluded.lng,seen_at=clock_timestamp()
          """,
      nativeQuery = true)
  int upsert(UUID riderId, double lat, double lng);
}
