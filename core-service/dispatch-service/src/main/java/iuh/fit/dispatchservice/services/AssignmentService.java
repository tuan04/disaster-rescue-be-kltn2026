package iuh.fit.dispatchservice.services;

import iuh.fit.common.logging.BusinessLog;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.common.grpc.TeamInfoResponse;
import iuh.fit.common.kafka.dto.RescueAcceptedEvent;
import iuh.fit.common.kafka.dto.RescueRejectedEvent;
import iuh.fit.common.kafka.dto.RescueAssignedEvent;
import org.springframework.context.ApplicationEventPublisher;
import iuh.fit.common.kafka.dto.RescueCompletedEvent;
import iuh.fit.common.response.PageResponse;
import iuh.fit.dispatchservice.client.ResourceTeamGrpcClient;
import iuh.fit.dispatchservice.dtos.projection.TeamRescueStatisticsProjection;
import iuh.fit.dispatchservice.dtos.request.RescueAssignmentRequest;
import iuh.fit.dispatchservice.dtos.response.AssignmentResponse;
import iuh.fit.dispatchservice.dtos.response.AssignmentTrackResponse;
import iuh.fit.dispatchservice.dtos.response.OngoingAssignmentResponse;
import iuh.fit.dispatchservice.dtos.response.TeamAssignmentHistoryResponse;
import iuh.fit.dispatchservice.dtos.response.TeamRescueStatisticsResponse;
import iuh.fit.dispatchservice.entity.Assignment;
import iuh.fit.dispatchservice.entity.RescueRequest;
import iuh.fit.dispatchservice.entity.TeamLocationLog;
import iuh.fit.dispatchservice.enums.AssignmentStatus;
import iuh.fit.dispatchservice.enums.RequestStatus;
import iuh.fit.dispatchservice.repositories.AssignmentRepository;
import iuh.fit.dispatchservice.repositories.LocationRepository;
import iuh.fit.dispatchservice.repositories.TeamLocationLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import iuh.fit.common.kafka.dto.RescueCanceledEvent;
import iuh.fit.dispatchservice.dtos.response.MapPointDetailResponse;
import iuh.fit.dispatchservice.entity.MapPoint;
import iuh.fit.dispatchservice.enums.PointType;
import iuh.fit.dispatchservice.kafka.producer.RescueEventProducer;
import iuh.fit.dispatchservice.utils.AssignmentMapper;
import iuh.fit.dispatchservice.utils.MapPointMapper;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentService {

    private final AssignmentRepository assignmentRepository;
    private final LocationRepository locationRepository;
    private final TeamLocationLogRepository teamLocationLogRepository;
    private final TeamLocationTrackService teamLocationTrackService;
    private final AssignmentMapper assignmentMapper;
    private final RescueService rescueService;
    private final ResourceTeamGrpcClient resourceTeamGrpcClient;
    private final RescueEventProducer rescueEventProducer;
    private final MapPointMapper mapPointMapper;
    private final ApplicationEventPublisher applicationEventPublisher;

    private Assignment findById(UUID assignmentId) {
        return assignmentRepository.findById(assignmentId)
                .or(() -> assignmentRepository.findByRescueRequestIdAndStatus(assignmentId, AssignmentStatus.ACCEPTED))
                .orElseThrow(
                        () -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy nhiệm vụ cứu hộ"));
    }

    private Assignment createAssignment(UUID requestId, UUID leaderId, String notes, AssignmentStatus initialStatus) {
        RescueRequest rescueRequest = rescueService.getRescueRequest(requestId);

        TeamInfoResponse teamInfo = resourceTeamGrpcClient.getTeamByLeaderId(leaderId);

        Assignment assignment = Assignment.builder()
                .rescueRequest(rescueRequest)
                .campaignTeamId(UUID.fromString(teamInfo.getCampaignTeamId()))
                .assignedTeamName(teamInfo.getTeamName())
                .leaderPhone(teamInfo.getLeaderPhone())
                .status(initialStatus)
                .notes(notes)
                .build();

        if (initialStatus == AssignmentStatus.ACCEPTED) {
            rescueRequest.setStatus(RequestStatus.ACCEPTED);
            assignment.setRespondedAt(LocalDateTime.now());
        }

        return assignmentRepository.save(assignment);
    }

    @Transactional
    public List<Assignment> assignRescueByTeam(UUID requestId, UUID coordinatorId, List<RescueAssignmentRequest> assignmentRequests) {
        if (coordinatorId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Thiếu thông tin người điều phối");
        }
        if (assignmentRequests == null || assignmentRequests.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "Danh sách phân công cứu hộ không được để trống");
        }

        RescueRequest rescueRequest = rescueService.getRescueRequest(requestId);

        MapPoint mapPoint = rescueRequest.getMapPoint();
        UUID locationId = mapPoint != null ? mapPoint.getLocationId() : null;
        if (locationId == null || !locationRepository.existsByIdAndUserId(locationId, coordinatorId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN,
                    "Bạn chỉ được điều phối SOS trong khu vực được phân công");
        }

        List<Assignment> assignmentsToSave = assignmentRequests.stream()
                .map(req -> Assignment.builder()
                        .rescueRequest(rescueRequest)
                        .campaignTeamId(req.campaignTeamId())
                        .assignedTeamName(req.teamName())
                        .leaderPhone(req.leaderPhone())
                        .notes(req.note())
                        .status(AssignmentStatus.ASSIGNED)
                        .build())
                .toList();

        List<Assignment> savedAssignments = assignmentRepository.saveAll(assignmentsToSave);
        for (Assignment assignment : savedAssignments) {
            applicationEventPublisher.publishEvent(new RescueAssignedEvent(
                    assignment.getId(), requestId, assignment.getCampaignTeamId(),
                    assignment.getAssignedTeamName(), Instant.now()));
        }
        BusinessLog.afterCommit(log, "event=rescue_teams_assigned service=dispatch-service rescueRequestId={} count={}", requestId, savedAssignments.size());
        return savedAssignments;
    }

    @Transactional
    public Assignment acceptRescueByLeader(UUID requestId, UUID leaderId, String notes) {
        Assignment assignment = createAssignment(requestId, leaderId, notes, AssignmentStatus.ACCEPTED);
        onAssignmentAccepted(assignment);
        BusinessLog.afterCommit(log, "event=rescue_assignment_accepted service=dispatch-service assignmentId={} rescueRequestId={} userId={}", assignment.getId(), requestId, leaderId);
        return assignment;
    }

    @Transactional
    public Assignment acceptAssignedRescueByTeam(UUID teamId, UUID requestId, String note) {

        if (teamId == null || requestId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "teamId và requestId không được để trống");
        }

        Assignment assignment = assignmentRepository.findByCampaignTeamIdAndRescueRequestId(teamId, requestId, AssignmentStatus.ASSIGNED)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhiệm vụ phân công cho đội cứu hộ này"));

        if (assignment.getStatus() == AssignmentStatus.ACCEPTED) {
            throw new BusinessException(ErrorCode.CONFLICT, "Đội cứu hộ đã tiếp nhận nhiệm vụ này trước đó");
        }

        if (assignment.getStatus() != AssignmentStatus.ASSIGNED) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "Nhiệm vụ không ở trạng thái chờ tiếp nhận (trạng thái hiện tại: " + assignment.getStatus() + ")");
        }

        RescueRequest rescueRequest = assignment.getRescueRequest();
        if (rescueRequest.getStatus() != RequestStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "Yêu cầu cứu hộ này đã có đội khác tiếp nhận hoặc đã kết thúc");
        }

        // Cập nhật trạng thái yêu cầu cứu nạn thành ACCEPTED
        rescueRequest.setStatus(RequestStatus.ACCEPTED);

        // Cập nhật trạng thái nhiệm vụ của đội thành ACCEPTED
        assignment.setStatus(AssignmentStatus.ACCEPTED);
        assignment.setRespondedAt(LocalDateTime.now());
        if (note != null && !note.trim().isEmpty()) {
            assignment.setNotes(assignment.getNotes() != null && !assignment.getNotes().isEmpty()
                    ? assignment.getNotes() + " | " + note.trim()
                    : note.trim());
        }

        Assignment saved = assignmentRepository.save(assignment);
        onAssignmentAccepted(saved);
        BusinessLog.afterCommit(log, "event=rescue_assignment_accepted service=dispatch-service assignmentId={} rescueRequestId={} teamId={}", saved.getId(), requestId, teamId);
        return saved;
    }

    private void onAssignmentAccepted(Assignment assignment) {
        RescueAcceptedEvent event = new RescueAcceptedEvent(
                assignment.getId(),
                assignment.getRescueRequest().getId(),
                assignment.getCampaignTeamId(),
                assignment.getAssignedTeamName(),
                assignment.getLeaderPhone(),
                Instant.now());
        applicationEventPublisher.publishEvent(event);
        teamLocationTrackService.startTracking(assignment.getCampaignTeamId(), assignment.getId());
    }

    @Transactional
    public void rejectAssignedRescueByTeam(UUID teamId, UUID requestId, String reason) {
        if (teamId == null || requestId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "teamId và requestId không được để trống");
        }

        Assignment assignment = assignmentRepository.findByCampaignTeamIdAndRescueRequestId(teamId, requestId, AssignmentStatus.ASSIGNED)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND,
                        "Không tìm thấy nhiệm vụ phân công cho đội cứu hộ này"));

        if (assignment.getStatus() == AssignmentStatus.REJECTED) {
            throw new BusinessException(ErrorCode.CONFLICT, "Đội cứu hộ đã từ chối nhiệm vụ này trước đó");
        }

        if (assignment.getStatus() != AssignmentStatus.ASSIGNED) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "Chỉ có thể từ chối nhiệm vụ đang ở trạng thái chờ tiếp nhận (trạng thái hiện tại: " + assignment.getStatus() + ")");
        }

        assignment.setStatus(AssignmentStatus.REJECTED);
        assignment.setRespondedAt(LocalDateTime.now());
        if (reason != null && !reason.trim().isEmpty()) {
            String rejectNote = "Lý do từ chối: " + reason.trim();
            assignment.setNotes(assignment.getNotes() != null && !assignment.getNotes().isEmpty()
                    ? assignment.getNotes() + " | " + rejectNote
                    : rejectNote);
        }

        assignmentRepository.save(assignment);

        applicationEventPublisher.publishEvent(new RescueRejectedEvent(
                assignment.getId(), requestId, assignment.getCampaignTeamId(),
                assignment.getAssignedTeamName(), reason == null ? null : reason.trim(), Instant.now())
        );

        BusinessLog.afterCommit(log, "event=rescue_assignment_rejected service=dispatch-service assignmentId={} rescueRequestId={} teamId={}",
                assignment.getId(), assignment.getRescueRequest().getId(), assignment.getCampaignTeamId());
    }

    public List<MapPointDetailResponse> getPendingAssignmentsByTeamId(UUID teamId) {
        if (teamId == null) {
            return List.of();
        }

        List<Assignment> assignments = assignmentRepository.findPendingAssignmentsByTeam(
                teamId,
                AssignmentStatus.ASSIGNED,
                RequestStatus.PENDING
        );

        return assignments.stream()
                .map(assignment -> {
                    RescueRequest rescue = assignment.getRescueRequest();
                    MapPoint mp = rescue != null ? rescue.getMapPoint() : null;
                    Point loc = mp != null ? mp.getLocation() : null;
                    double lat = mapPointMapper.toLatitude(loc);
                    double lng = mapPointMapper.toLongitude(loc);
                    String address = mp != null ? mp.getAddress() : null;
                    LocalDateTime createdAt = mp != null ? mp.getCreatedAt() : (rescue != null ? rescue.getCreatedAt() : null);

                    return new MapPointDetailResponse(
                            rescue != null ? rescue.getId() : null,
                            PointType.SOS,
                            lat,
                            lng,
                            address,
                            createdAt,
                            rescue != null ? mapPointMapper.toResDTO(rescue) : null
                    );
                })
                .toList();
    }

    private void validateLeaderOwnsAssignment(Assignment assignment, UUID leaderId) {
        boolean isLeader;
        try {
            isLeader = resourceTeamGrpcClient.isLeaderOfTeam(leaderId, assignment.getCampaignTeamId());
        } catch (Exception e) {
            log.error("event=leader_verification_failed service=dispatch-service userId={} errorType={}", leaderId, e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể xác thực thông tin đội cứu hộ");
        }

        if (!isLeader) {
            throw new BusinessException(ErrorCode.FORBIDDEN,
                    "Bạn không phải là trưởng đội của đội cứu hộ được phân công nhiệm vụ này");
        }
    }

    @Transactional
    public void complete(UUID assignmentId, UUID leaderId) {
        Assignment assignment = findById(assignmentId);

        if (assignment.getStatus() != AssignmentStatus.ACCEPTED) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    "Chỉ có thể hoàn thành nhiệm vụ đang ở trạng thái ACCEPTED");
        }

        validateLeaderOwnsAssignment(assignment, leaderId);

        assignment.setStatus(AssignmentStatus.COMPLETED);
        LocalDateTime now = LocalDateTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        assignment.setCompletedAt(now);

        RescueRequest rescueRequest = assignment.getRescueRequest();
        if (rescueRequest.getStatus() != RequestStatus.COMPLETED || rescueRequest.getCompleteAt() == null) {
            rescueRequest.setCompleteAt(now);
        }
        rescueRequest.setStatus(RequestStatus.COMPLETED);

        RescueCompletedEvent event = new RescueCompletedEvent(
                assignment.getId(),
                rescueRequest.getId(),
                assignment.getCampaignTeamId(),
                java.time.Instant.now());
        rescueEventProducer.publishRescueCompletedEvent(event);
        if (assignment.getDistanceMeters() == null) {
            assignment.setDistanceMeters(0.0);
        }
        teamLocationTrackService.finishTracking(
                assignment.getCampaignTeamId(),
                assignment.getId()
        );
        BusinessLog.afterCommit(log, "event=rescue_assignment_completed service=dispatch-service assignmentId={} rescueRequestId={} teamId={}",
                assignment.getId(), assignment.getRescueRequest().getId(), assignment.getCampaignTeamId());
    }

    @Transactional
    public void cancel(UUID assignmentId, UUID leaderId, String reason) {
        Assignment assignment = findById(assignmentId);

        if (assignment.getStatus() != AssignmentStatus.ACCEPTED) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    "Chỉ có thể hủy nhiệm vụ đang ở trạng thái ACCEPTED");
        }

        validateLeaderOwnsAssignment(assignment, leaderId);

        assignment.setStatus(AssignmentStatus.CANCELED);
        assignment.setNotes(reason.trim());

        RescueRequest rescueRequest = assignment.getRescueRequest();
        rescueRequest.setStatus(RequestStatus.PENDING);

        RescueCanceledEvent event = new RescueCanceledEvent(
                assignment.getId(),
                rescueRequest.getId(),
                assignment.getCampaignTeamId(),
                reason.trim(),
                java.time.Instant.now());
        rescueEventProducer.publishRescueCanceledEvent(event);
        if (assignment.getDistanceMeters() == null) {
            assignment.setDistanceMeters(0.0);
        }
        teamLocationTrackService.finishTracking(
                assignment.getCampaignTeamId(),
                assignment.getId()
        );
        BusinessLog.afterCommit(log, "event=rescue_assignment_canceled service=dispatch-service assignmentId={} rescueRequestId={} teamId={}",
                assignment.getId(), assignment.getRescueRequest().getId(), assignment.getCampaignTeamId());
    }

    public AssignmentResponse getActiveMissionByTeam(UUID teamId) {
        if (teamId == null) {
            return null;
        }

        return assignmentRepository
                .findByCampaignTeamIdAndStatus(teamId, AssignmentStatus.ACCEPTED)
                .map(AssignmentResponse::fromEntity)
                .orElse(null);
    }


    public List<AssignmentResponse> getAssignmentByRequestId(UUID requestId) {
        List<Assignment> assignments = assignmentRepository.findByRescueRequestIdOrderByCreatedAtDesc(requestId);
        return assignments.stream()
                .map(AssignmentResponse::fromEntity)
                .toList();
    }



    public AssignmentResponse getActiveAssignmentByRequestId(UUID requestId) {
        if (requestId == null) {
            return null;
        }

        return assignmentRepository
                .findByRescueRequestIdAndStatus(requestId, AssignmentStatus.ACCEPTED)
                .map(AssignmentResponse::fromEntity)
                .orElse(null);
    }



    @Transactional(readOnly = true)
    public PageResponse<OngoingAssignmentResponse> getOngoingAssignments(
            int page,
            int size
    ) {
        if (page < 0) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    "page phải lớn hơn hoặc bằng 0"
            );
        }

        if (size < 1 || size > 100) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    "size phải từ 1 đến 100"
            );
        }

        List<AssignmentStatus> assignmentStatuses = List.of(
                AssignmentStatus.ASSIGNED,
                AssignmentStatus.ACCEPTED
        );

        List<RequestStatus> requestStatuses = List.of(
                RequestStatus.PENDING,
                RequestStatus.ACCEPTED
        );

        // Thứ tự sắp xếp đã được quy định trong truy vấn repository.
        Page<OngoingAssignmentResponse> result =
                assignmentRepository.findOngoingAssignments(
                        assignmentStatuses,
                        requestStatuses,
                        PageRequest.of(page, size)
                );

        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public TeamRescueStatisticsResponse getTeamStatistics(UUID teamId) {
        if (teamId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "teamId không được để trống");
        }

        TeamRescueStatisticsProjection stats = assignmentRepository.aggregateTeamStatistics(teamId);
        if (stats == null) {
            return new TeamRescueStatisticsResponse(0L, 0L, 0L, 0.0, null);
        }

        long completedCount = stats.getTotalCompletedCases() != null ? stats.getTotalCompletedCases() : 0L;
        long canceledCount = stats.getTotalCanceledCases() != null ? stats.getTotalCanceledCases() : 0L;
        long rejectedCount = stats.getTotalRejectedCases() != null ? stats.getTotalRejectedCases() : 0L;
        double totalDistanceMeters = stats.getTotalDistanceMeters() != null
                ? Math.round(stats.getTotalDistanceMeters() * 10.0) / 10.0
                : 0.0;
        Double avgDurationMinutes = stats.getAverageDurationMinutes() != null
                ? Math.round(stats.getAverageDurationMinutes() * 10.0) / 10.0
                : null;

        return new TeamRescueStatisticsResponse(
                completedCount,
                canceledCount,
                rejectedCount,
                totalDistanceMeters,
                avgDurationMinutes
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<TeamAssignmentHistoryResponse> getTeamAssignmentHistory(
            UUID teamId,
            AssignmentStatus status,
            int page,
            int size
    ) {
        if (teamId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "teamId không được để trống");
        }
        if (page < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "page phải lớn hơn hoặc bằng 0");
        }
        if (size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "size phải từ 1 đến 100");
        }

        List<AssignmentStatus> targetStatuses = status != null
                ? List.of(status)
                : List.of(AssignmentStatus.COMPLETED, AssignmentStatus.CANCELED, AssignmentStatus.REJECTED);

        Page<Assignment> assignmentPage = assignmentRepository.findTeamHistoryByStatuses(
                teamId,
                targetStatuses,
                PageRequest.of(page, size)
        );

        return PageResponse.from(assignmentPage.map(assignmentMapper::toHistoryResponse));
    }

    @Transactional(readOnly = true)
    public AssignmentTrackResponse getAssignmentTrack(UUID assignmentId) {
        if (assignmentId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "assignmentId không được để trống");
        }

        Assignment assignment = assignmentRepository.findWithRequestAndMapPointById(assignmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy nhiệm vụ cứu hộ"));

        RescueRequest rescue = assignment.getRescueRequest();
        MapPoint mp = rescue != null ? rescue.getMapPoint() : null;
        Point loc = mp != null ? mp.getLocation() : null;

        List<TeamLocationLog> segments = teamLocationLogRepository.findByAssignmentIdOrderByStartedAtAscIdAsc(assignmentId);
        List<List<Double>> coordinates = new ArrayList<>();
        double fallbackDistanceMeters = 0.0;
        LocalDateTime startedAt = null;
        LocalDateTime endedAt = null;

        for (TeamLocationLog segment : segments) {
            if (segment.getDistanceMeters() != null) {
                fallbackDistanceMeters += segment.getDistanceMeters();
            }
            if (segment.getStartedAt() != null && (startedAt == null || segment.getStartedAt().isBefore(startedAt))) {
                startedAt = segment.getStartedAt();
            }
            if (segment.getEndedAt() != null && (endedAt == null || segment.getEndedAt().isAfter(endedAt))) {
                endedAt = segment.getEndedAt();
            }
            LineString lineString = segment.getLineString();
            if (lineString == null) {
                continue;
            }
            for (Coordinate coord : lineString.getCoordinates()) {
                double lng = coord.getX();
                double lat = coord.getY();
                if (!coordinates.isEmpty()) {
                    List<Double> last = coordinates.get(coordinates.size() - 1);
                    if (Double.compare(last.get(0), lng) == 0 && Double.compare(last.get(1), lat) == 0) {
                        continue;
                    }
                }
                coordinates.add(List.of(lng, lat));
            }
        }

        double totalDistanceMeters = assignment.getDistanceMeters() != null
                ? assignment.getDistanceMeters()
                : fallbackDistanceMeters;

        return new AssignmentTrackResponse(
                assignment.getId(),
                rescue != null ? rescue.getCode() : null,
                loc != null ? mapPointMapper.toLatitude(loc) : null,
                loc != null ? mapPointMapper.toLongitude(loc) : null,
                mp != null ? mp.getAddress() : null,
                Math.round(totalDistanceMeters * 10.0) / 10.0,
                startedAt,
                endedAt,
                List.copyOf(coordinates)
        );
    }
}
