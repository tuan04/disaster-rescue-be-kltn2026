package iuh.fit.resourcemanagementservice.events.consumer;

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
    public void consumeRescueAssignedEvent(RescueAssignedEvent event) {
        log.info("event=rescue_assignment_received service=resource-management-service teamId={}", event.teamId());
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
}
