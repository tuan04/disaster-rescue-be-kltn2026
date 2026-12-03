package iuh.fit.dispatchservice.kafka.producer;

import iuh.fit.common.kafka.dto.RescueAcceptedEvent;
import iuh.fit.common.kafka.dto.RescueAssignedEvent;
import iuh.fit.common.kafka.dto.RescueRejectedEvent;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import iuh.fit.common.kafka.dto.RescueCanceledEvent;
import iuh.fit.common.kafka.dto.RescueCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RescueEventProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishRescueRejectedEvent(RescueRejectedEvent event) {
        log.info("event=rescue_rejected_publish_requested service=dispatch-service topic={} assignmentId={}",
                RescueRejectedEvent.TOPIC_NAME, event.assignmentId());
        try {
            kafkaTemplate.send(RescueRejectedEvent.TOPIC_NAME, event.teamId().toString(), event)
                    .whenComplete((result, exception) -> {
                        if (exception != null) {
                            log.error("event=rescue_rejected_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                                    RescueRejectedEvent.TOPIC_NAME, event.assignmentId(), exception.getClass().getSimpleName());
                        }
                    });
        } catch (RuntimeException exception) {
            log.error("event=rescue_rejected_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                    RescueRejectedEvent.TOPIC_NAME, event.assignmentId(), exception.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishRescueAssignedEvent(RescueAssignedEvent event) {
        log.info("event=rescue_assigned_publish_requested service=dispatch-service topic={} assignmentId={}",
                RescueAssignedEvent.TOPIC_NAME, event.assignmentId());
        try {
            kafkaTemplate.send(RescueAssignedEvent.TOPIC_NAME, event.teamId().toString(), event)
                    .whenComplete((result, exception) -> {
                        if (exception != null) {
                            log.error("event=rescue_assigned_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                                    RescueAssignedEvent.TOPIC_NAME, event.assignmentId(), exception.getClass().getSimpleName());
                        }
                    });
        } catch (RuntimeException exception) {
            log.error("event=rescue_assigned_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                    RescueAssignedEvent.TOPIC_NAME, event.assignmentId(), exception.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishRescueAcceptedEvent(RescueAcceptedEvent event) {
        log.info("event=rescue_accepted_publish_requested service=dispatch-service topic={} assignmentId={}", RescueAcceptedEvent.TOPIC_NAME, event.assignmentId());
        try {
            kafkaTemplate.send(RescueAcceptedEvent.TOPIC_NAME, event.teamId().toString(), event)
                    .whenComplete((result, exception) -> {
                        if (exception != null) {
                            log.error("event=rescue_accepted_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                                    RescueAcceptedEvent.TOPIC_NAME, event.assignmentId(), exception.getClass().getSimpleName());
                        }
                    });
        } catch (RuntimeException exception) {
            log.error("event=rescue_accepted_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                    RescueAcceptedEvent.TOPIC_NAME, event.assignmentId(), exception.getClass().getSimpleName());
        }
    }

    public void publishRescueCompletedEvent(RescueCompletedEvent event) {
        log.info("event=rescue_completed_publish_requested service=dispatch-service topic={} assignmentId={}", RescueCompletedEvent.TOPIC_NAME, event.assignmentId());
        kafkaTemplate.send(
                RescueCompletedEvent.TOPIC_NAME,
                event.campaignTeamId().toString(),
                event);
    }

    public void publishRescueCanceledEvent(RescueCanceledEvent event) {
        log.info("event=rescue_canceled_publish_requested service=dispatch-service topic={} assignmentId={}", RescueCanceledEvent.TOPIC_NAME, event.assignmentId());
        kafkaTemplate.send(
                RescueCanceledEvent.TOPIC_NAME,
                event.campaignTeamId().toString(),
                event);
    }
}
