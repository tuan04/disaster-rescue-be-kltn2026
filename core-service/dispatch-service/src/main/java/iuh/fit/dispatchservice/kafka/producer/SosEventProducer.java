package iuh.fit.dispatchservice.kafka.producer;

import iuh.fit.common.kafka.dto.SOSResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.CompletableFuture;

@Slf4j
@Component
@RequiredArgsConstructor
public class SosEventProducer {
    private static final String SOS_TOPIC = "sos-event";

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ThreadPoolTaskScheduler dispatchSocialTaskScheduler;

    public void publishSOSEvent(SOSResponse sosResponse) {
        Runnable sendTask = () -> {
            log.info("event=sos_event_publish_requested service=dispatch-service topic={} rescueRequestId={}",
                    SOS_TOPIC, sosResponse.id());
            try {
                kafkaTemplate.send(SOS_TOPIC, sosResponse.id().toString(), sosResponse)
                        .whenComplete((result, exception) -> {
                            if (exception != null) {
                                log.error("event=sos_event_publish_failed service=dispatch-service topic={} rescueRequestId={} errorType={}",
                                        SOS_TOPIC, sosResponse.id(), exception.getClass().getSimpleName());
                            }
                        });
            } catch (RuntimeException exception) {
                log.error("event=sos_event_publish_failed service=dispatch-service topic={} rescueRequestId={} errorType={}",
                        SOS_TOPIC, sosResponse.id(), exception.getClass().getSimpleName());
            }
        };

        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(sendTask, dispatchSocialTaskScheduler);
                }
            });
        } else {
            CompletableFuture.runAsync(sendTask, dispatchSocialTaskScheduler);
        }
    }
}
