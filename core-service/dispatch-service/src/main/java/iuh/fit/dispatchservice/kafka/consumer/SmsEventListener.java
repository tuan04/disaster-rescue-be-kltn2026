package iuh.fit.dispatchservice.kafka.consumer;

import iuh.fit.common.kafka.dto.SOSRequest;
import iuh.fit.dispatchservice.enums.RequestSource;
import iuh.fit.dispatchservice.services.RescueService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SmsEventListener {
    private final RescueService rescueService;

    @KafkaListener(topics = "sms-sos-topic")
    public void handleSmsEvent(SOSRequest event) {
        log.info("event=sms_sos_received service=dispatch-service");
        rescueService.createSOSRequest(event, null, null ,RequestSource.SMS);
    }
}
