package iuh.fit.resourcemanagementservice.dtos.response;

import iuh.fit.resourcemanagementservice.entity.CampaignTeam;
import iuh.fit.resourcemanagementservice.enums.TeamStatus;
import iuh.fit.resourcemanagementservice.enums.TeamApprovalStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record TeamResponse(
        UUID id,
        String code,
        UUID campaignId,
        String campaignName,
        TeamStatus status,
        LocalDateTime createdAt,
        List<String> vehicles,
        String teamName,
        String imageUrl,
        UUID leaderId,
        String leaderName,
        String leaderPhone,
        TeamApprovalStatus approvalStatus,
        LocalDateTime requestedAt,
        LocalDateTime reviewedAt,
        UUID reviewedBy,
        String rejectionReason
) {
    public static TeamResponse fromEntity(CampaignTeam team) {
        return new TeamResponse(
                team.getId(),
                team.getCode(),
                team.getCampaign() != null ? team.getCampaign().getId() : null,
                team.getCampaign() != null ? team.getCampaign().getName() : null,
                team.getStatus(),
                team.getCreatedAt(),
                team.getVehicles(),
                team.getTeamName(),
                team.getImageUrl(),
                team.getLeaderId(),
                team.getLeaderName(),
                team.getLeaderPhone(),
                team.getApprovalStatus(),
                team.getRequestedAt(),
                team.getReviewedAt(),
                team.getReviewedBy(),
                team.getRejectionReason()
        );
    }
}
