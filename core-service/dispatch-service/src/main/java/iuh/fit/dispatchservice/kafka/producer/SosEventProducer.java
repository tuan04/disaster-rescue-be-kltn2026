package iuh.fit.dispatchservice.kafka.producer;

import iuh.fit.common.kafka.dto.SOSResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SosEventProducer {
    private final KafkaTemplate<String, Object> kafkaTemplate;


    public void publishSOSEvent(SOSResponse sosResponse) {
        log.info("event=sos_event_publish_requested service=dispatch-service topic=sos-event rescueRequestId={}",
                sosResponse.id());
        kafkaTemplate.send(
                "sos-event",
                sosResponse.id().toString(),
                sosResponse
        );
    }
}
