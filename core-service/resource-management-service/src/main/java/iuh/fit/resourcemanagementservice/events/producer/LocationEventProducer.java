package iuh.fit.resourcemanagementservice.events.producer;

import iuh.fit.common.kafka.dto.TeamLocationUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@RequiredArgsConstructor
@Component
public class LocationEventProducer {
    private final KafkaTemplate<String, Object> kafkaTemplate;
    final String LOCATION_TOPIC = "location-events";

    public void publishTeamLocationUpdateEvent(TeamLocationUpdatedEvent teamLocation) {
        log.debug("event=team_location_publish_requested service=resource-management-service topic={} teamId={}",
                LOCATION_TOPIC, teamLocation.teamId());
        kafkaTemplate.send(
                LOCATION_TOPIC,
                teamLocation.teamId().toString(),
                teamLocation
        );
    }
}
