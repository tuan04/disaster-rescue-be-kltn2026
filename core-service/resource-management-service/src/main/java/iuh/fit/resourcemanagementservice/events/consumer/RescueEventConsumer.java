package iuh.fit.resourcemanagementservice.events.consumer;

import iuh.fit.common.kafka.dto.RescueAcceptedEvent;
import iuh.fit.common.kafka.dto.RescueCanceledEvent;
import iuh.fit.common.kafka.dto.RescueAssignedEvent;
import iuh.fit.common.kafka.dto.RescueRejectedEvent;
import iuh.fit.common.kafka.dto.RescueCompletedEvent;
import iuh.fit.resourcemanagementservice.services.CampaignTeamService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@KafkaListener(topics = {
        RescueCompletedEvent.TOPIC_NAME,
        RescueAssignedEvent.TOPIC_NAME,
        RescueRejectedEvent.TOPIC_NAME
})
@RequiredArgsConstructor
public class RescueEventConsumer {

    private final CampaignTeamService campaignTeamService;

    @KafkaHandler
    public void consumeRescueAcceptedEvent(RescueAcceptedEvent event) {
        log.info("event=rescue_acceptance_received service=resource-management-service rescueRequestId={} teamId={}",
                event.requestId(), event.teamId());
        campaignTeamService.setTeamBusy(event.teamId());
    }

    @KafkaHandler
    public void consumeRescueRejectedEvent(RescueRejectedEvent event) {
        log.info("event=rescue_rejection_received service=resource-management-service teamId={}", event.teamId());
        campaignTeamService.setTeamReady(event.teamId());
    }

    @KafkaHandler
    public void consumeRescueCompletedEvent(RescueCompletedEvent event) {
        log.info("event=rescue_completion_received service=resource-management-service rescueRequestId={}", event.requestId());
        campaignTeamService.setTeamReady(event.campaignTeamId());
    }

    @KafkaHandler
    public void consumeRescueCanceledEvent(RescueCanceledEvent event) {
        log.info("event=rescue_cancellation_received service=resource-management-service rescueRequestId={}", event.requestId());
        campaignTeamService.setTeamReady(event.campaignTeamId());
    }

    @KafkaHandler(isDefault = true)
    public void handleUnknownEvent(Object event) {
        log.debug("event=kafka_message_ignored service=resource-management-service topic={} payloadType={}",
                RescueCompletedEvent.TOPIC_NAME, event != null ? event.getClass().getSimpleName() : "null");
    }
}
