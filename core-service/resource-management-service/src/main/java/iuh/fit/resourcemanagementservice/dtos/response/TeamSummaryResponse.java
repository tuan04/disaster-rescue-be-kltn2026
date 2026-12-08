package iuh.fit.resourcemanagementservice.dtos.response;

import iuh.fit.resourcemanagementservice.entity.CampaignTeam;
import iuh.fit.resourcemanagementservice.enums.TeamApprovalStatus;
import iuh.fit.resourcemanagementservice.enums.TeamStatus;

import java.util.List;
import java.util.UUID;

public record TeamSummaryResponse(
        UUID id,
        String code,
        String teamName,
        String imageUrl,
        String leaderName,
        String leaderPhone,
        List<String> vehicles,
        String campaignName,
        TeamStatus status,
        TeamApprovalStatus approvalStatus
) {
    public static TeamSummaryResponse fromEntity(CampaignTeam team) {
        return new TeamSummaryResponse(
                team.getId(),
                team.getCode(),
                team.getTeamName(),
                team.getImageUrl(),
                team.getLeaderName(),
                team.getLeaderPhone(),
                team.getVehicles(),
                team.getCampaign() != null ? team.getCampaign().getName() : null,
                team.getStatus(),
                team.getApprovalStatus()
        );
    }
}
