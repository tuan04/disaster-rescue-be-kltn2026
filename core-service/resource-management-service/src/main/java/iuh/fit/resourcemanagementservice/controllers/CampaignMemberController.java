package iuh.fit.resourcemanagementservice.controllers;

import iuh.fit.common.response.ApiResponse;
import iuh.fit.resourcemanagementservice.dtos.request.AddMembersRequest;
import iuh.fit.resourcemanagementservice.dtos.request.JoinTeamRequest;
import iuh.fit.resourcemanagementservice.dtos.response.MemberResponse;
import iuh.fit.resourcemanagementservice.dtos.response.TeamInvitationResponse;
import iuh.fit.resourcemanagementservice.enums.MembershipStatus;
import iuh.fit.resourcemanagementservice.security.RequireRoles;
import iuh.fit.resourcemanagementservice.services.CampaignMemberService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/campaign-members")
@RequiredArgsConstructor
public class CampaignMemberController {

    private final CampaignMemberService campaignMemberService;

    /**
     * API Lấy danh sách thành viên của Đội Cứu hộ
     */
    @RequireRoles
    @GetMapping("/team/{teamId}")
    public ResponseEntity<ApiResponse<List<MemberResponse>>> getTeamMembers(
            @PathVariable("teamId") UUID teamId,
            @RequestParam(value = "status", required = false) MembershipStatus status
    ) {
        List<MemberResponse> response = campaignMemberService.getTeamMembers(teamId, status);
        return ResponseEntity.ok(ApiResponse.success(response, "Lấy danh sách thành viên đội cứu hộ thành công"));
    }

    /**
     * API Thêm danh sách thành viên vào Đội Cứu hộ
     */
    @RequireRoles({"LEADER", "RESCUER", "ADMIN", "COORDINATOR"})
    @PostMapping("/team/{teamId}")
    public ResponseEntity<ApiResponse<List<MemberResponse>>> addMembers(
            @PathVariable("teamId") UUID teamId,
            @RequestHeader(value = "X-User-Id", required = false) UUID currentUserId,
            @Valid @RequestBody AddMembersRequest request
    ) {
        List<MemberResponse> response = campaignMemberService.addMembers(teamId, currentUserId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Đã gửi lời mời tham gia đội"));
    }

    /**
     * API Xóa thành viên khỏi Đội Cứu hộ
     */
    @RequireRoles({"LEADER", "RESCUER", "ADMIN", "COORDINATOR"})
    @DeleteMapping("/team/{teamId}/{memberId}")
    public ResponseEntity<ApiResponse<Void>> removeMember(
            @PathVariable("teamId") UUID teamId,
            @PathVariable("memberId") UUID memberId,
            @RequestHeader(value = "X-User-Id", required = false) UUID currentUserId
    ) {
        campaignMemberService.removeMember(teamId, currentUserId, memberId);
        return ResponseEntity.ok(ApiResponse.success(null, "Xóa thành viên khỏi đội cứu hộ thành công"));
    }

    /**
     * API Cứu hộ viên xem danh sách các lời mời tham gia đội của mình
     */
    @RequireRoles
    @GetMapping("/my-invitations")
    public ResponseEntity<ApiResponse<List<TeamInvitationResponse>>> getMyInvitations(
            @RequestHeader(value = "X-User-Id", required = false) UUID rescuerId
    ) {
        List<TeamInvitationResponse> response = campaignMemberService.getMyInvitations(rescuerId);
        return ResponseEntity.ok(ApiResponse.success(response, "Lấy danh sách lời mời thành công"));
    }

    /**
     * API Cứu hộ viên chấp nhận lời mời tham gia đội
     */
    @RequireRoles({"RESCUER", "LEADER", "ADMIN", "COORDINATOR"})
    @PostMapping("/invitations/{membershipId}/accept")
    public ResponseEntity<ApiResponse<MemberResponse>> acceptInvitation(
            @PathVariable("membershipId") UUID membershipId,
            @RequestHeader(value = "X-User-Id", required = false) UUID rescuerId
    ) {
        MemberResponse response = campaignMemberService.acceptInvitation(membershipId, rescuerId);
        return ResponseEntity.ok(ApiResponse.success(response, "Đã tham gia đội cứu hộ thành công"));
    }

    /**
     * API Cứu hộ viên từ chối lời mời tham gia đội
     */
    @RequireRoles({"RESCUER", "LEADER", "ADMIN", "COORDINATOR"})
    @PostMapping("/invitations/{membershipId}/decline")
    public ResponseEntity<ApiResponse<MemberResponse>> declineInvitation(
            @PathVariable("membershipId") UUID membershipId,
            @RequestHeader(value = "X-User-Id", required = false) UUID rescuerId
    ) {
        MemberResponse response = campaignMemberService.declineInvitation(membershipId, rescuerId);
        return ResponseEntity.ok(ApiResponse.success(response, "Đã từ chối lời mời tham gia đội cứu hộ"));
    }

    /**
     * API Cứu hộ viên xin gia nhập đội cứu hộ
     */
    @RequireRoles({"RESCUER", "LEADER", "ADMIN", "COORDINATOR"})
    @PostMapping("/team/{teamId}/join-request")
    public ResponseEntity<ApiResponse<MemberResponse>> requestToJoinTeam(
            @PathVariable("teamId") UUID teamId,
            @RequestHeader(value = "X-User-Id", required = false) UUID rescuerId,
            @Valid @RequestBody JoinTeamRequest request
    ) {
        MemberResponse response = campaignMemberService.requestToJoinTeam(teamId, rescuerId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "Đã gửi yêu cầu gia nhập đội cứu hộ"));
    }

    /**
     * API Cứu hộ viên hủy yêu cầu xin gia nhập đội
     */
    @RequireRoles({"RESCUER", "LEADER", "ADMIN", "COORDINATOR"})
    @PostMapping("/join-requests/{membershipId}/cancel")
    public ResponseEntity<ApiResponse<MemberResponse>> cancelJoinRequest(
            @PathVariable("membershipId") UUID membershipId,
            @RequestHeader(value = "X-User-Id", required = false) UUID rescuerId
    ) {
        MemberResponse response = campaignMemberService.cancelJoinRequest(membershipId, rescuerId);
        return ResponseEntity.ok(ApiResponse.success(response, "Đã hủy yêu cầu gia nhập đội cứu hộ"));
    }

    /**
     * API Đội trưởng phê duyệt yêu cầu xin gia nhập đội
     */
    @RequireRoles({"LEADER", "RESCUER", "ADMIN", "COORDINATOR"})
    @PostMapping("/join-requests/{membershipId}/approve")
    public ResponseEntity<ApiResponse<MemberResponse>> approveJoinRequest(
            @PathVariable("membershipId") UUID membershipId,
            @RequestHeader(value = "X-User-Id", required = false) UUID leaderId
    ) {
        MemberResponse response = campaignMemberService.approveJoinRequest(membershipId, leaderId);
        return ResponseEntity.ok(ApiResponse.success(response, "Duyệt yêu cầu gia nhập đội thành công"));
    }

    /**
     * API Đội trưởng từ chối yêu cầu xin gia nhập đội
     */
    @RequireRoles({"LEADER", "RESCUER", "ADMIN", "COORDINATOR"})
    @PostMapping("/join-requests/{membershipId}/reject")
    public ResponseEntity<ApiResponse<MemberResponse>> rejectJoinRequest(
            @PathVariable("membershipId") UUID membershipId,
            @RequestHeader(value = "X-User-Id", required = false) UUID leaderId
    ) {
        MemberResponse response = campaignMemberService.rejectJoinRequest(membershipId, leaderId);
        return ResponseEntity.ok(ApiResponse.success(response, "Đã từ chối yêu cầu gia nhập đội"));
    }
}
