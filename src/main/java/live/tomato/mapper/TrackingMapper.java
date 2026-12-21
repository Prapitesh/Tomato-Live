package live.tomato.mapper;

import live.tomato.dto.TrackingResponse;
import live.tomato.enums.OrderStatus;
import live.tomato.repository.projection.TrackingSnapshot;
import org.springframework.stereotype.Component;

@Component
public class TrackingMapper {
  public TrackingResponse toResponse(TrackingSnapshot row) {
    return new TrackingResponse(
        row.getId(),
        OrderStatus.valueOf(row.getStatus()),
        row.getPaid(),
        row.getRiderId(),
        row.getLat(),
        row.getLng(),
        row.getSeenAt(),
        row.getOnline(),
        row.getStageSeconds(),
        row.getEtaMinutes());
  }
}
