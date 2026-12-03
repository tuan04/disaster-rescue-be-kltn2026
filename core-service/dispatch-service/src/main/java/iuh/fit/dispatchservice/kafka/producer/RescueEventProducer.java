package iuh.fit.dispatchservice.kafka.producer;

import iuh.fit.common.kafka.dto.RescueAcceptedEvent;
import iuh.fit.common.kafka.dto.RescueAssignedEvent;
import iuh.fit.common.kafka.dto.RescueCanceledEvent;
import iuh.fit.common.kafka.dto.RescueCompletedEvent;
import iuh.fit.common.kafka.dto.RescueRejectedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.CompletableFuture;

@Slf4j
@Component
@RequiredArgsConstructor
public class RescueEventProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ThreadPoolTaskScheduler dispatchSocialTaskScheduler;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishRescueRejectedEvent(RescueRejectedEvent event) {
        sendAsync(
                RescueRejectedEvent.TOPIC_NAME,
                event.teamId().toString(),
                event,
                "rescue_rejected",
                event.assignmentId().toString()
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishRescueAssignedEvent(RescueAssignedEvent event) {
        sendAsync(
                RescueAssignedEvent.TOPIC_NAME,
                event.teamId().toString(),
                event,
                "rescue_assigned",
                event.assignmentId().toString()
        );
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishRescueAcceptedEvent(RescueAcceptedEvent event) {
        sendAsync(
                RescueAcceptedEvent.TOPIC_NAME,
                event.teamId().toString(),
                event,
                "rescue_accepted",
                event.assignmentId().toString()
        );
    }

    public void publishRescueCompletedEvent(RescueCompletedEvent event) {
        runAsyncAfterCommit(() -> sendNow(
                RescueCompletedEvent.TOPIC_NAME,
                event.campaignTeamId().toString(),
                event,
                "rescue_completed",
                event.assignmentId().toString()
        ));
    }

    public void publishRescueCanceledEvent(RescueCanceledEvent event) {
        runAsyncAfterCommit(() -> sendNow(
                RescueCanceledEvent.TOPIC_NAME,
                event.campaignTeamId().toString(),
                event,
                "rescue_canceled",
                event.assignmentId().toString()
        ));
    }

    private void sendAsync(String topic, String key, Object payload, String eventPrefix, String assignmentId) {
        CompletableFuture.runAsync(
                () -> sendNow(topic, key, payload, eventPrefix, assignmentId),
                dispatchSocialTaskScheduler
        );
    }

    private void runAsyncAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(action, dispatchSocialTaskScheduler);
                }
            });
        } else {
            CompletableFuture.runAsync(action, dispatchSocialTaskScheduler);
        }
    }

    private void sendNow(String topic, String key, Object payload, String eventPrefix, String assignmentId) {
        log.info("event={}_publish_requested service=dispatch-service topic={} assignmentId={}",
                eventPrefix, topic, assignmentId);
        try {
            kafkaTemplate.send(topic, key, payload)
                    .whenComplete((result, exception) -> {
                        if (exception != null) {
                            log.error("event={}_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                                    eventPrefix, topic, assignmentId, exception.getClass().getSimpleName());
                        }
                    });
        } catch (RuntimeException exception) {
            log.error("event={}_publish_failed service=dispatch-service topic={} assignmentId={} errorType={}",
                    eventPrefix, topic, assignmentId, exception.getClass().getSimpleName());
        }
    }
}
