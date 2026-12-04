package iuh.fit.integration.dtos.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DirectSmsRequest(
        @NotBlank @Size(max = 32) String senderPhone,
        @NotBlank @Size(max = 900) String rawMessage) {
}
