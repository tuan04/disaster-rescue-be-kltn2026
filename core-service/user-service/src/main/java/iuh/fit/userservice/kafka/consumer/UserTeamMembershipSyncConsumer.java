package iuh.fit.userservice.kafka.consumer;

import iuh.fit.common.kafka.dto.UserTeamMembershipSyncEvent;
import iuh.fit.userservice.enums.RoleInTeamEnum;
import iuh.fit.userservice.repository.VolunteerProfileRepository;
import lombok.RequiredArgsConstructor;
import iuh.fit.common.logging.BusinessLog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserTeamMembershipSyncConsumer {

    private final VolunteerProfileRepository volunteerProfileRepository;

    @Transactional
    @KafkaListener(topics = UserTeamMembershipSyncEvent.TOPIC_NAME, groupId = "user-service-group")
    public void consumeUserTeamSyncEvent(UserTeamMembershipSyncEvent event) {
        if (event == null || event.userId() == null) {
            log.warn("event=team_membership_sync_ignored service=user-service reason=missing_user_id");
            return;
        }

        RoleInTeamEnum targetRole = RoleInTeamEnum.RESCUER;
        if (event.roleInTeam() != null && !event.roleInTeam().isBlank()) {
            try {
                targetRole = RoleInTeamEnum.valueOf(event.roleInTeam().trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                log.warn("event=team_membership_role_defaulted service=user-service userId={} reason=invalid_role",
                        event.userId());
            }
        }

        final RoleInTeamEnum finalRole = targetRole;
        volunteerProfileRepository.findById(event.userId()).ifPresentOrElse(
                profile -> {
                    profile.setTeamId(event.teamId());
                    profile.setTeamName(event.teamName());
                    profile.setCurrentRoleInTeam(finalRole);
                    volunteerProfileRepository.save(profile);
                    BusinessLog.afterCommit(log, "event=team_membership_synced service=user-service userId={} teamId={} roleInTeam={}",
                            event.userId(), event.teamId(), finalRole);
                },
                () -> log.warn("event=team_membership_sync_ignored service=user-service reason=profile_not_found userId={}", event.userId())
        );
    }
}
