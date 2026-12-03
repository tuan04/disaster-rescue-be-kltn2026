package iuh.fit.dispatchservice.kafka.consumer;

import lombok.extern.slf4j.Slf4j;


import iuh.fit.common.kafka.dto.AIEvaluationNotificationResponse;
import iuh.fit.dispatchservice.services.RescueService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SosEventListener {
    private final RescueService rescueService;

    @KafkaListener(topics = "sos-evaluated-topic")
    public void handleSosEvaluated(AIEvaluationNotificationResponse event){
        log.info("event=ai_evaluation_received service=dispatch-service rescueRequestId={}", event == null ? null : event.requestId());
        rescueService.updateSOSByAI(event);
    }
}
