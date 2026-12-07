package iuh.fit.dispatchservice.controllers;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.common.response.ApiResponse;
import iuh.fit.common.response.PageResponse;
import iuh.fit.dispatchservice.dtos.request.CancelAssignmentRequest;
import iuh.fit.dispatchservice.dtos.request.RescueAssignmentRequest;
import iuh.fit.dispatchservice.dtos.response.AssignmentResponse;
import iuh.fit.dispatchservice.dtos.response.AssignmentTrackResponse;
import iuh.fit.dispatchservice.dtos.response.MapPointDetailResponse;
import iuh.fit.dispatchservice.dtos.response.OngoingAssignmentResponse;
import iuh.fit.dispatchservice.dtos.response.TeamAssignmentHistoryResponse;
import iuh.fit.dispatchservice.dtos.response.TeamRescueStatisticsResponse;
import iuh.fit.dispatchservice.entity.Assignment;
import iuh.fit.dispatchservice.enums.AssignmentStatus;
import iuh.fit.dispatchservice.services.AssignmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/assignments")
@RequiredArgsConstructor
public class AssignmentController {

    private final AssignmentService assignmentService;

    private UUID resolveUserId(Jwt jwt, UUID headerUserId) {
        if (jwt != null) {
            String claimId = jwt.getClaimAsString("id");
            if (claimId != null && !claimId.isBlank()) {
                return UUID.fromString(claimId);
            }
        }
        if (headerUserId != null) {
            return headerUserId;
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED, "Không xác định được danh tính người dùng");
    }

    private String resolveUserRole(Jwt jwt, String headerRole) {
        if (jwt != null) {
            String claimRole = jwt.getClaimAsString("role");
            if (claimRole != null && !claimRole.isBlank()) {
                return claimRole;
            }
        }
        return headerRole;
    }

    @PostMapping("/rescue-requests/{requestId}/accept")
    public ResponseEntity<ApiResponse<AssignmentResponse>> acceptRescueByLeader(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestParam(required = false, defaultValue = "") String note) {
        UUID leaderId = resolveUserId(jwt, headerUserId);
        Assignment assignment = assignmentService.acceptRescueByLeader(
                requestId,
                leaderId,
                note);
        return ResponseEntity.ok(ApiResponse.success(AssignmentResponse.fromEntity(assignment)));
    }

    @PostMapping("/rescue-requests/{requestId}/assign")
    public ResponseEntity<ApiResponse<List<AssignmentResponse>>> assignRescueByLeader(
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @RequestBody @Valid List<RescueAssignmentRequest> assignmentRequests
    ) {
        UUID coordinatorId = resolveUserId(jwt, headerUserId);
        String actorRole = resolveUserRole(jwt, headerRole);
        List<Assignment> assignments = assignmentService.assignRescueByTeam(
                requestId,
                coordinatorId,
                actorRole,
                assignmentRequests
        );
        return ResponseEntity.ok(ApiResponse.success(assignments.stream().map(AssignmentResponse::fromEntity).toList()));
    }

    @GetMapping("/{requestId}")
    public ResponseEntity<ApiResponse<List<AssignmentResponse>>> getAssignmentByRequestId(
            @PathVariable("requestId") UUID requestId) {
        List<AssignmentResponse> response = assignmentService.getAssignmentByRequestId(requestId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/teams/{teamId}/rescue-requests/{requestId}/accept")
    public ResponseEntity<ApiResponse<AssignmentResponse>> acceptAssignedRescue(
            @PathVariable UUID teamId,
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestParam(required = false) String note) {
        UUID leaderId = resolveUserId(jwt, headerUserId);
        Assignment assignment = assignmentService.acceptAssignedRescueByTeam(
                teamId,
                requestId,
                leaderId,
                note
        );
        return ResponseEntity.ok(ApiResponse.success(AssignmentResponse.fromEntity(assignment), "Tiếp nhận nhiệm vụ cứu hộ thành công"));
    }

    @PostMapping("/teams/{teamId}/rescue-requests/{requestId}/reject")
    public ResponseEntity<ApiResponse<Void>> rejectAssignedRescue(
            @PathVariable UUID teamId,
            @PathVariable UUID requestId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @RequestParam(required = false) String reason) {
        UUID leaderId = resolveUserId(jwt, headerUserId);
        assignmentService.rejectAssignedRescueByTeam(
                teamId,
                requestId,
                leaderId,
                reason);
        return ResponseEntity.ok(ApiResponse.success(null, "Từ chối nhiệm vụ cứu hộ thành công"));
    }

    @GetMapping("/teams/{teamId}/pending")
    public ResponseEntity<ApiResponse<List<MapPointDetailResponse>>> getPendingAssignmentsByTeamId(
            @PathVariable UUID teamId) {
        List<MapPointDetailResponse> response = assignmentService.getPendingAssignmentsByTeamId(teamId);
        return ResponseEntity.ok(ApiResponse.success(response, "Lấy danh sách nhiệm vụ chờ tiếp nhận thành công"));
    }

    @GetMapping("/teams/{teamId}/active")
    public ResponseEntity<ApiResponse<AssignmentResponse>> getActiveMissionByTeam(
            @PathVariable(value = "teamId") UUID teamId) {
        AssignmentResponse response = assignmentService.getActiveMissionByTeam(teamId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/rescue-requests/{requestId}/active")
    public ResponseEntity<ApiResponse<AssignmentResponse>> getActiveAssignmentByRequestId(
            @PathVariable(value = "requestId") UUID requestId) {
        AssignmentResponse response = assignmentService.getActiveAssignmentByRequestId(requestId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/{assignmentId}/complete")
    public ResponseEntity<Void> complete(
            @PathVariable UUID assignmentId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId) {
        UUID leaderId = resolveUserId(jwt, headerUserId);
        assignmentService.complete(assignmentId, leaderId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{assignmentId}/cancel")
    public ResponseEntity<Void> cancel(
            @PathVariable UUID assignmentId,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-User-Id", required = false) UUID headerUserId,
            @Valid @RequestBody CancelAssignmentRequest request) {
        UUID leaderId = resolveUserId(jwt, headerUserId);
        assignmentService.cancel(assignmentId, leaderId, request.reason());
        return ResponseEntity.noContent().build();
    }


    @GetMapping("/ongoing")
    public ResponseEntity<ApiResponse<PageResponse<OngoingAssignmentResponse>>>
    getOngoingAssignments(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size
    ) {
        PageResponse<OngoingAssignmentResponse> response =
                assignmentService.getOngoingAssignments(page, size);

        return ResponseEntity.ok(
                ApiResponse.success(
                        response,
                        "Lấy danh sách nhiệm vụ đang thực hiện thành công"
                )
        );
    }

    @GetMapping("/teams/{teamId}/statistics")
    public ResponseEntity<ApiResponse<TeamRescueStatisticsResponse>> getTeamStatistics(
            @PathVariable UUID teamId) {
        TeamRescueStatisticsResponse response = assignmentService.getTeamStatistics(teamId);
        return ResponseEntity.ok(ApiResponse.success(response, "Lấy thống kê cứu hộ của đội thành công"));
    }

    @GetMapping("/teams/{teamId}/history")
    public ResponseEntity<ApiResponse<PageResponse<TeamAssignmentHistoryResponse>>> getTeamAssignmentHistory(
            @PathVariable UUID teamId,
            @RequestParam(required = false) AssignmentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        PageResponse<TeamAssignmentHistoryResponse> response =
                assignmentService.getTeamAssignmentHistory(teamId, status, page, size);
        return ResponseEntity.ok(ApiResponse.success(response, "Lấy lịch sử cứu hộ của đội thành công"));
    }

    @GetMapping("/{assignmentId}/track")
    public ResponseEntity<ApiResponse<AssignmentTrackResponse>> getAssignmentTrack(
            @PathVariable UUID assignmentId) {
        AssignmentTrackResponse response = assignmentService.getAssignmentTrack(assignmentId);
        return ResponseEntity.ok(ApiResponse.success(response, "Lấy hành trình ca cứu hộ thành công"));
    }
}
