package iuh.fit.integration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

@Slf4j
@SpringBootApplication(scanBasePackages = {"iuh.fit.integration", "iuh.fit.common"})
public class IntegrationServiceApplication {

    @EventListener(ApplicationReadyEvent.class)
    public void logReady() {
        log.info("event=service_ready service=integration-service");
    }

    public static void main(String[] args) {
        SpringApplication.run(IntegrationServiceApplication.class, args);
    }

}