package iuh.fit.notificationservice.controller;

import iuh.fit.common.response.ApiResponse;
import iuh.fit.notificationservice.dtos.RescueChatMessageDto;
import iuh.fit.notificationservice.dtos.RescueChatRoomResponse;
import iuh.fit.notificationservice.dtos.SendRescueChatMessageRequest;
import iuh.fit.notificationservice.services.RescueChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications/rescue-chats/{requestId}/messages")
@RequiredArgsConstructor
public class RescueChatController {

    private final RescueChatService rescueChatService;

    @GetMapping
    public ResponseEntity<ApiResponse<RescueChatRoomResponse>> getMessages(
            @PathVariable("requestId") UUID requestId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId
    ) {
        UUID actorId = extractActorId(jwt);
        RescueChatRoomResponse response = rescueChatService.getRoomMessages(requestId, actorId, deviceId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RescueChatMessageDto>> sendMessage(
            @PathVariable("requestId") UUID requestId,
            @RequestBody SendRescueChatMessageRequest request,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId
    ) {
        UUID actorId = extractActorId(jwt);
        RescueChatMessageDto message = rescueChatService.sendMessage(requestId, actorId, deviceId, request);
        return ResponseEntity.ok(ApiResponse.success(message, "Gửi tin nhắn thành công"));
    }

    private UUID extractActorId(Jwt jwt) {
        if (jwt == null) {
            return null;
        }
        String rawId = jwt.getClaimAsString("id");
        return (rawId != null && !rawId.isBlank()) ? UUID.fromString(rawId) : null;
    }
}
