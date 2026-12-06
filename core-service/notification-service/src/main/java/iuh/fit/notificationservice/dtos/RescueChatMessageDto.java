package iuh.fit.notificationservice.dtos;

import java.time.Instant;
import java.util.UUID;

public record RescueChatMessageDto(
        UUID id,
        UUID rescueRequestId,
        UUID assignmentId,
        String senderKey,
        String senderName,
        String senderRole,
        String content,
        Instant createdAt
) {
}
