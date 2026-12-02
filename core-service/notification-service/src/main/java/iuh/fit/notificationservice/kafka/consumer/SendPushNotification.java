package iuh.fit.notificationservice.kafka.consumer;

import iuh.fit.common.kafka.dto.SOSResponse;
import iuh.fit.notificationservice.services.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SendPushNotification {

    private final NotificationService notificationService;

    @KafkaListener(topics = "sos-event", groupId = "notification-group")
    public void sendPushNotification(SOSResponse event) {
        log.info("event=sos_received service=notification-service rescueRequestId={}", event == null ? null : event.id());
        notificationService.processSOSEvent(event);
    }
}
