package iuh.fit.notificationservice.dtos;

import java.util.List;
import java.util.UUID;

public record RescueChatRoomResponse(
        UUID rescueRequestId,
        UUID assignmentId,
        String teamName,
        String mySenderKey,
        boolean canSend,
        List<RescueChatMessageDto> messages
) {
}
