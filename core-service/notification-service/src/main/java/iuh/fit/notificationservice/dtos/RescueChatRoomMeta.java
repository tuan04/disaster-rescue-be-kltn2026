package iuh.fit.notificationservice.dtos;

import java.time.Instant;
import java.util.UUID;

public record RescueChatRoomMeta(
        UUID rescueRequestId,
        UUID assignmentId,
        UUID teamId,
        String teamName,
        UUID reporterId,
        String reporterDeviceId,
        Instant acceptedAt
) {
}
