package iuh.fit.integration.kafka.producer;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import iuh.fit.common.kafka.dto.SOSRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SmsEventProducer {
    private static final String TOPIC_NAME = "sms-sos-topic";
    private final KafkaTemplate<String, Object> kafkaTemplate;

    // Acknowledge the webhook only after the broker accepts the event.
    public void publishSmsEventAndWait(SOSRequest smsEvent) {
        try {
            kafkaTemplate.send(TOPIC_NAME, smsEvent.getReporterPhone(), smsEvent)
                    .get(10, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new BusinessException(
                    ErrorCode.BAD_GATEWAY, "Gửi SMS đến Kafka bị gián đoạn");
        } catch (ExecutionException | TimeoutException
                 | RuntimeException exception) {
            throw new BusinessException(
                    ErrorCode.BAD_GATEWAY, "Chưa xác nhận được Kafka đã nhận SMS");
        }
    }

    public void publishSmsEvent(SOSRequest smsEvent) {
        log.info("event=sms_sos_event_publish_requested service=integration-service topic={}", TOPIC_NAME);
        kafkaTemplate.send(TOPIC_NAME, smsEvent);
    }
}
