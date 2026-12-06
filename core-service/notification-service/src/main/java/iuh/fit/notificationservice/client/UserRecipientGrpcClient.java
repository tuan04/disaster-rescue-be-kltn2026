package iuh.fit.notificationservice.client;

import iuh.fit.common.grpc.GetNotificationUserIdsRequest;
import iuh.fit.common.grpc.GetUsersByIdsRequest;
import iuh.fit.common.grpc.UserGrpcServiceGrpc;
import iuh.fit.common.grpc.UserInfoGrpcResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserRecipientGrpcClient {

    private static final int PAGE_SIZE = 500;
    private static final long TIMEOUT_SECONDS = 5;

    private final UserGrpcServiceGrpc.UserGrpcServiceBlockingStub userStub;

    public String findDisplayNameByUserId(UUID userId) {
        if (userId == null) {
            return null;
        }
        try {
            var request = GetUsersByIdsRequest.newBuilder()
                    .addUserIds(userId.toString())
                    .build();
            var response = userStub
                    .withDeadlineAfter(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .getUsersByIds(request);
            for (UserInfoGrpcResponse user : response.getUsersList()) {
                if (user.getFullName() != null && !user.getFullName().isBlank()) {
                    return user.getFullName().trim();
                }
            }
        } catch (Exception ex) {
            log.warn("event=chat_user_name_lookup_failed service=notification-service userId={} reason={}",
                    userId, ex.getMessage());
        }
        return null;
    }

    public List<UUID> findAllUserIds() {
        List<UUID> userIds = new ArrayList<>();
        int page = 0;

        while (true) {
            var request = GetNotificationUserIdsRequest.newBuilder()
                    .setPage(page)
                    .setSize(PAGE_SIZE)
                    .build();

            var response = userStub
                    .withDeadlineAfter(
                            TIMEOUT_SECONDS,
                            TimeUnit.SECONDS
                    )
                    .getNotificationUserIds(request);

            for (String rawUserId : response.getUserIdsList()) {
                userIds.add(UUID.fromString(rawUserId));
            }

            if (!response.getHasNext()) {
                break;
            }

            page++;
        }

        return List.copyOf(userIds);
    }
}