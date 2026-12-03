package iuh.fit.userservice;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

@Slf4j
@SpringBootApplication(scanBasePackages = {"iuh.fit.userservice", "iuh.fit.common"})
public class UserServiceApplication {

    @EventListener(ApplicationReadyEvent.class)
    public void logReady() {
        log.info("event=service_ready service=user-service");
    }

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }

}
