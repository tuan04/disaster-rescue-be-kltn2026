package iuh.fit.notificationservice.services;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.common.kafka.dto.RescueAcceptedEvent;
import iuh.fit.common.utils.DeviceIdUtils;
import iuh.fit.notificationservice.client.UserRecipientGrpcClient;
import iuh.fit.notificationservice.dtos.RescueChatMessageDto;
import iuh.fit.notificationservice.dtos.RescueChatRoomMeta;
import iuh.fit.notificationservice.dtos.RescueChatRoomResponse;
import iuh.fit.notificationservice.dtos.SendRescueChatMessageRequest;
import iuh.fit.notificationservice.redis.TeamRecipientService;
import iuh.fit.notificationservice.socket.WebSocketNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RescueChatService {

    public static final String CHAT_TOPIC_PREFIX = "/topic/rescue-chat/";
    private static final String META_KEY_PREFIX = "rescue:chat:meta:";
    private static final String MESSAGES_KEY_PREFIX = "rescue:chat:messages:";
    private static final String USER_NAME_KEY_PREFIX = "rescue:chat:user-name:";

    private static final Duration CHAT_TTL = Duration.ofHours(24);
    private static final Duration USER_NAME_CACHE_TTL = Duration.ofHours(1);
    private static final int MAX_STORED_MESSAGES = 200;
    private static final int MAX_CONTENT_LENGTH = 1000;

    private static final String ROLE_CITIZEN = "CITIZEN";
    private static final String ROLE_RESCUER_TEAM = "RESCUER_TEAM";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final TeamRecipientService teamRecipientService;
    private final UserRecipientGrpcClient userRecipientGrpcClient;
    private final WebSocketNotificationService webSocketNotificationService;

    private record ChatParticipant(String senderKey, String senderRole) {
    }

    /**
     * Khởi tạo phòng chat tạm thời trên Redis khi một đội cứu hộ tiếp nhận ca SOS.
     */
    public void openRoom(RescueAcceptedEvent event) {
        if (event == null || event.requestId() == null) {
            return;
        }
        RescueChatRoomMeta meta = new RescueChatRoomMeta(
                event.requestId(),
                event.assignmentId(),
                event.teamId(),
                event.teamName(),
                event.reporterId(),
                DeviceIdUtils.normalize(event.reporterDeviceId()),
                event.acceptedAt() != null ? event.acceptedAt() : Instant.now()
        );
        try {
            String encodedMeta = objectMapper.writeValueAsString(meta);
            stringRedisTemplate.delete(messagesKey(event.requestId()));
            stringRedisTemplate.opsForValue().set(metaKey(event.requestId()), encodedMeta, CHAT_TTL);
            log.info("event=rescue_chat_room_opened service=notification-service rescueRequestId={} assignmentId={} teamId={}",
                    event.requestId(), event.assignmentId(), event.teamId());
        } catch (Exception ex) {
            log.error("event=rescue_chat_room_open_failed service=notification-service rescueRequestId={} reason={}",
                    event.requestId(), ex.getMessage());
        }
    }

    /**
     * Giải phóng toàn bộ metadata và tin nhắn tạm trên Redis khi ca cứu hộ kết thúc hoặc bị hủy.
     */
    public void clearRoom(UUID requestId) {
        if (requestId == null) {
            return;
        }
        try {
            stringRedisTemplate.delete(List.of(metaKey(requestId), messagesKey(requestId)));
            log.info("event=rescue_chat_room_cleared service=notification-service rescueRequestId={}", requestId);
        } catch (Exception ex) {
            log.warn("event=rescue_chat_room_clear_failed service=notification-service rescueRequestId={} reason={}",
                    requestId, ex.getMessage());
        }
    }

    public RescueChatRoomResponse getRoomMessages(UUID requestId, UUID actorId, String deviceId) {
        RescueChatRoomMeta meta = readRoomMeta(requestId);
        if (meta == null) {
            throw new BusinessException(
                    ErrorCode.RESOURCE_NOT_FOUND,
                    "Phòng chat của ca cứu hộ này hiện không hoạt động hoặc đã kết thúc"
            );
        }

        ChatParticipant participant = resolveParticipant(meta, actorId, deviceId);
        List<RescueChatMessageDto> messages = readMessages(requestId);

        return new RescueChatRoomResponse(
                requestId,
                meta.assignmentId(),
                meta.teamName(),
                participant.senderKey(),
                true,
                messages
        );
    }

    public RescueChatMessageDto sendMessage(
            UUID requestId,
            UUID actorId,
            String deviceId,
            SendRescueChatMessageRequest request
    ) {
        String content = request != null && request.content() != null
                ? request.content().trim()
                : "";
        if (content.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Nội dung tin nhắn không được để trống");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    "Nội dung tin nhắn không được vượt quá " + MAX_CONTENT_LENGTH + " ký tự"
            );
        }

        RescueChatRoomMeta meta = readRoomMeta(requestId);
        if (meta == null) {
            throw new BusinessException(
                    ErrorCode.CONFLICT,
                    "Ca cứu hộ chưa được tiếp nhận hoặc đã kết thúc, không thể gửi tin nhắn"
            );
        }

        ChatParticipant participant = resolveParticipant(meta, actorId, deviceId);
        String senderName = resolveSenderName(actorId, participant.senderRole(), meta.teamName());

        RescueChatMessageDto message = new RescueChatMessageDto(
                UUID.randomUUID(),
                requestId,
                meta.assignmentId(),
                participant.senderKey(),
                senderName,
                participant.senderRole(),
                content,
                Instant.now()
        );

        saveMessageAndRefreshTtl(requestId, message);
        webSocketNotificationService.broadcast(CHAT_TOPIC_PREFIX + requestId, message);

        log.info("event=rescue_chat_message_sent service=notification-service rescueRequestId={} senderRole={}",
                requestId, participant.senderRole());
        return message;
    }

    private ChatParticipant resolveParticipant(RescueChatRoomMeta meta, UUID actorId, String rawDeviceId) {
        String normalizedDeviceId = DeviceIdUtils.normalize(rawDeviceId);

        if (actorId != null) {
            if (meta.reporterId() != null && actorId.equals(meta.reporterId())) {
                return new ChatParticipant("user:" + actorId, ROLE_CITIZEN);
            }

            if (meta.teamId() != null) {
                List<UUID> teamMemberIds = teamRecipientService.findUserIdsByTeamIds(List.of(meta.teamId()));
                if (teamMemberIds.contains(actorId)) {
                    return new ChatParticipant("user:" + actorId, ROLE_RESCUER_TEAM);
                }
            }

            // Trường hợp người bị nạn gửi SOS lúc chưa đăng nhập rồi đăng nhập lại trên cùng thiết bị
            if (normalizedDeviceId != null
                    && meta.reporterDeviceId() != null
                    && normalizedDeviceId.equals(meta.reporterDeviceId())) {
                return new ChatParticipant("user:" + actorId, ROLE_CITIZEN);
            }

            throw new BusinessException(
                    ErrorCode.FORBIDDEN,
                    "Bạn không thuộc ca cứu hộ này nên không có quyền truy cập đoạn chat"
            );
        }

        if (normalizedDeviceId != null
                && meta.reporterDeviceId() != null
                && normalizedDeviceId.equals(meta.reporterDeviceId())) {
            return new ChatParticipant("device:" + normalizedDeviceId, ROLE_CITIZEN);
        }

        throw new BusinessException(
                ErrorCode.FORBIDDEN,
                "Không xác thực được thiết bị hoặc tài khoản thuộc ca cứu hộ này"
        );
    }

    private String resolveSenderName(UUID actorId, String senderRole, String teamName) {
        if (actorId != null) {
            String cachedName = resolveCachedUserName(actorId);
            if (cachedName != null && !cachedName.isBlank()) {
                return cachedName;
            }
        }
        if (ROLE_RESCUER_TEAM.equals(senderRole)) {
            return (teamName != null && !teamName.isBlank()) ? teamName : "Đội cứu hộ";
        }
        return "Người bị nạn";
    }

    private String resolveCachedUserName(UUID userId) {
        String key = USER_NAME_KEY_PREFIX + userId;
        try {
            String cached = stringRedisTemplate.opsForValue().get(key);
            if (cached != null && !cached.isBlank()) {
                return cached;
            }
        } catch (Exception ex) {
            log.debug("event=chat_user_name_cache_read_failed userId={} reason={}", userId, ex.getMessage());
        }

        String displayName = userRecipientGrpcClient.findDisplayNameByUserId(userId);
        if (displayName != null && !displayName.isBlank()) {
            try {
                stringRedisTemplate.opsForValue().set(key, displayName, USER_NAME_CACHE_TTL);
            } catch (Exception ex) {
                log.debug("event=chat_user_name_cache_write_failed userId={} reason={}", userId, ex.getMessage());
            }
        }
        return displayName;
    }

    private void saveMessageAndRefreshTtl(UUID requestId, RescueChatMessageDto message) {
        try {
            String encoded = objectMapper.writeValueAsString(message);
            String msgKey = messagesKey(requestId);
            stringRedisTemplate.opsForList().rightPush(msgKey, encoded);
            stringRedisTemplate.opsForList().trim(msgKey, -MAX_STORED_MESSAGES, -1);
            // Gia hạn TTL 24h cho cả metadata và danh sách tin nhắn mỗi khi có tin mới
            stringRedisTemplate.expire(msgKey, CHAT_TTL);
            stringRedisTemplate.expire(metaKey(requestId), CHAT_TTL);
        } catch (Exception ex) {
            log.error("event=rescue_chat_message_save_failed service=notification-service rescueRequestId={} reason={}",
                    requestId, ex.getMessage());
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể lưu tin nhắn vào bộ nhớ tạm");
        }
    }

    private RescueChatRoomMeta readRoomMeta(UUID requestId) {
        if (requestId == null) {
            return null;
        }
        try {
            String raw = stringRedisTemplate.opsForValue().get(metaKey(requestId));
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return objectMapper.readValue(raw, RescueChatRoomMeta.class);
        } catch (Exception ex) {
            log.warn("event=rescue_chat_meta_read_failed service=notification-service rescueRequestId={} reason={}",
                    requestId, ex.getMessage());
            return null;
        }
    }

    private List<RescueChatMessageDto> readMessages(UUID requestId) {
        List<String> rawList = stringRedisTemplate.opsForList().range(messagesKey(requestId), 0, -1);
        if (rawList == null || rawList.isEmpty()) {
            return List.of();
        }
        List<RescueChatMessageDto> messages = new ArrayList<>(rawList.size());
        for (String raw : rawList) {
            try {
                messages.add(objectMapper.readValue(raw, RescueChatMessageDto.class));
            } catch (Exception ex) {
                log.warn("event=rescue_chat_message_parse_failed service=notification-service rescueRequestId={} reason={}",
                        requestId, ex.getMessage());
            }
        }
        return messages;
    }

    private String metaKey(UUID requestId) {
        return META_KEY_PREFIX + requestId;
    }

    private String messagesKey(UUID requestId) {
        return MESSAGES_KEY_PREFIX + requestId;
    }
}
