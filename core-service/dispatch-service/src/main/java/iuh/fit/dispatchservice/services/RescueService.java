package iuh.fit.dispatchservice.services;

import iuh.fit.common.logging.BusinessLog;

import lombok.extern.slf4j.Slf4j;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.common.kafka.dto.AIEvaluationNotificationResponse;
import iuh.fit.common.kafka.dto.RescueCanceledEvent;
import iuh.fit.common.kafka.dto.SOSRequest;
import iuh.fit.common.kafka.dto.SOSResponse;
import iuh.fit.common.response.PageResponse;
import iuh.fit.common.utils.DeviceIdUtils;
import iuh.fit.common.utils.PhoneUtils;
import iuh.fit.dispatchservice.dtos.projection.RescueRequestStatusProjection;
import iuh.fit.dispatchservice.dtos.request.RescueRequestFilterRequest;
import iuh.fit.dispatchservice.dtos.request.UpdateSOSRequest;
import iuh.fit.dispatchservice.dtos.response.RescueRequestListResponse;
import iuh.fit.dispatchservice.entity.Assignment;
import iuh.fit.dispatchservice.entity.Location;
import iuh.fit.dispatchservice.entity.MapPoint;
import iuh.fit.dispatchservice.entity.RescueRequest;
import iuh.fit.dispatchservice.enums.AssignmentStatus;
import iuh.fit.dispatchservice.enums.EmergencyLevel;
import iuh.fit.dispatchservice.enums.PointType;
import iuh.fit.dispatchservice.enums.RequestSource;
import iuh.fit.dispatchservice.enums.RequestStatus;
import iuh.fit.dispatchservice.kafka.producer.RescueEventProducer;
import iuh.fit.dispatchservice.kafka.producer.SosEventProducer;
import iuh.fit.dispatchservice.repositories.AssignmentRepository;
import iuh.fit.dispatchservice.repositories.LocationRepository;
import iuh.fit.dispatchservice.repositories.MapPointRepository;
import iuh.fit.dispatchservice.repositories.RescueRequestRepository;
import iuh.fit.dispatchservice.repositories.specifications.RescueRequestSearchSpecification;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RescueService {
    private static final int MAX_STATUS_BATCH_SIZE = 50;
    private static final double DUPLICATE_SOS_RADIUS_METERS = 50.0;

    private final RescueRequestRepository rescueRequestRepository;
    private final AssignmentRepository assignmentRepository;
    private final MapPointRepository mapPointRepository;
    private final LocationRepository locationRepository;
    private final SosEventProducer sosEventProducer;
    private final RescueEventProducer rescueEventProducer;
    private final TeamLocationTrackService teamLocationTrackService;
    private final GeometryFactory geometryFactory = new GeometryFactory(new PrecisionModel(), 4326);

    public RescueRequest getRescueRequest(UUID requestId) {
        return rescueRequestRepository.findById(requestId)
                .orElseThrow(
                        () -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu cứu hộ"));
    }

    public RescueRequest getRescueRequestForUpdate(UUID requestId) {
        return rescueRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(
                        () -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu cứu hộ"));
    }

    // Đọc dữ liệu và chuyển entity thành DTO trong cùng transaction.
    @Transactional(readOnly = true)
    public PageResponse<RescueRequestListResponse> getRequests(
            RescueRequestFilterRequest request,
            int page, int size
    ) {
        Sort sort = Sort.by(
                Sort.Order.desc("createdAt"),
                Sort.Order.desc("id")
        );
        // page=0 là trang đầu.
        Pageable pageable = PageRequest.of(
                page,
                size,
                sort
        );

        var specification = RescueRequestSearchSpecification.filter(request);

        // Repository thực hiện truy vấn dữ liệu và lấy tổng số phù hợp.
        Page<RescueRequest> result = rescueRequestRepository.findAll(
                specification,
                pageable
        );

        Page<RescueRequestListResponse> responsePage = result.map(
                RescueRequestListResponse::from
        );
        return PageResponse.from(responsePage);
    }

    @Transactional(readOnly = true)
    public Map<UUID, RequestStatus> getStatusesByIds(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        List<UUID> limitedIds = ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .limit(MAX_STATUS_BATCH_SIZE)
                .toList();
        if (limitedIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, RequestStatus> result = new HashMap<>(limitedIds.size());
        for (RescueRequestStatusProjection item : rescueRequestRepository.findStatusesByIdIn(limitedIds)) {
            if (item.getId() != null && item.getStatus() != null) {
                result.put(item.getId(), item.getStatus());
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<RescueRequestListResponse> getMyRequests(UUID reporterId) {
        if (reporterId == null) {
            return List.of();
        }
        return rescueRequestRepository.findByReporterIdOrderByCreatedAtDescIdDesc(reporterId)
                .stream()
                .map(RescueRequestListResponse::from)
                .toList();
    }

    @Transactional
    public SOSResponse createSOSRequest(
            SOSRequest sosRequest,
            UUID reporterId,
            String reporterDeviceId,
            RequestSource source
    ) {
        RequestSource resolvedSource = source != null ? source : RequestSource.APP;
        String normalizedPhone = PhoneUtils.normalize(sosRequest.getReporterPhone());
        String normalizedDeviceId = DeviceIdUtils.normalize(reporterDeviceId);

        if (normalizedPhone != null && !normalizedPhone.isBlank()
                && sosRequest.getLongitude() != null && sosRequest.getLatitude() != null) {
            RescueRequest existing = rescueRequestRepository.findActiveDuplicateForUpdate(
                    normalizedPhone,
                    sosRequest.getLongitude(),
                    sosRequest.getLatitude(),
                    DUPLICATE_SOS_RADIUS_METERS
            ).orElse(null);

            if (existing != null) {
                boolean updated = false;
                if (existing.getReporterId() == null && reporterId != null) {
                    existing.setReporterId(reporterId);
                    updated = true;
                }
                if (existing.getReporterDeviceId() == null && normalizedDeviceId != null) {
                    existing.setReporterDeviceId(normalizedDeviceId);
                    updated = true;
                }

                String incomingContent = sosRequest.getContent() != null ? sosRequest.getContent().trim() : "";
                String currentContent = existing.getContent() != null ? existing.getContent().trim() : "";
                if (!incomingContent.isEmpty() && !incomingContent.equals(currentContent)) {
                    existing.setContent(incomingContent);
                    updated = true;
                }

                RescueRequest mergedRequest = updated ? rescueRequestRepository.save(existing) : existing;
                SOSResponse mergedResponse = buildSOSResponse(
                        mergedRequest,
                        "UPDATED",
                        sosRequest.getLatitude(),
                        sosRequest.getLongitude(),
                        resolveRadiusMeters(mergedRequest)
                );

                if (updated) {
                    sosEventProducer.publishSOSEvent(mergedResponse);
                }
                BusinessLog.afterCommit(
                        log,
                        "event=sos_deduplicated_merged service=dispatch-service rescueRequestId={} incomingSource={} status={}",
                        mergedRequest.getId(),
                        resolvedSource,
                        mergedRequest.getStatus()
                );
                return mergedResponse;
            }
        }

        Point sosPoint = geometryFactory.createPoint(
                new Coordinate(sosRequest.getLongitude(), sosRequest.getLatitude())
        );

        Location matchedLocation = locationRepository.findLocationContainingCoordinates(
                        sosRequest.getLongitude(), sosRequest.getLatitude())
                .orElse(null);

        UUID matchedLocationId = matchedLocation != null ? matchedLocation.getId() : null;
        Integer radiusMeters = (matchedLocation != null && matchedLocation.getRadiusMeters() != null)
                ? matchedLocation.getRadiusMeters()
                : 5000;

        MapPoint mapPoint = MapPoint.builder()
                .pointType(PointType.SOS)
                .isVisible(true)
                .location(sosPoint)
                .locationId(matchedLocationId)
                .build();
        MapPoint savedMapPoint = mapPointRepository.save(mapPoint);

        RescueRequest rescueRequest = RescueRequest.builder()
                .reporterPhone(normalizedPhone != null ? normalizedPhone : sosRequest.getReporterPhone())
                .content(sosRequest.getContent())
                .mapPoint(savedMapPoint)
                .source(resolvedSource)
                .reporterId(reporterId)
                .reporterDeviceId(normalizedDeviceId)
                .emergencyLevel(EmergencyLevel.LOW)
                .status(RequestStatus.PENDING)
                .build();
        RescueRequest savedRescueRequest = rescueRequestRepository.save(rescueRequest);

        SOSResponse req = buildSOSResponse(
                savedRescueRequest,
                "CREATED",
                sosRequest.getLatitude(),
                sosRequest.getLongitude(),
                radiusMeters
        );

        sosEventProducer.publishSOSEvent(req);
        BusinessLog.afterCommit(log, "event=sos_created service=dispatch-service rescueRequestId={} userId={} source={}", savedRescueRequest.getId(), reporterId, resolvedSource);
        return req;
    }

    @Transactional
    public SOSResponse updateSOSRequest(UpdateSOSRequest updateSOSRequest) {
        RescueRequest existingRequest = rescueRequestRepository.findByIdForUpdate(updateSOSRequest.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu cứu hộ"));

        // Mobile chỉ gửi các trường được sửa; không xóa dữ liệu/trạng thái còn lại.
        if (updateSOSRequest.getReporterPhone() != null) {
            existingRequest.setReporterPhone(updateSOSRequest.getReporterPhone());
        }
        if (updateSOSRequest.getContent() != null) {
            existingRequest.setContent(updateSOSRequest.getContent());
        }
        if (updateSOSRequest.getStatus() != null) {
            if (updateSOSRequest.getStatus() == RequestStatus.COMPLETED
                    && (existingRequest.getStatus() != RequestStatus.COMPLETED || existingRequest.getCompleteAt() == null)) {
                existingRequest.setCompleteAt(java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
            }
            existingRequest.setStatus(updateSOSRequest.getStatus());
            if (updateSOSRequest.getStatus() == RequestStatus.SAFE) {
                LocalDateTime now = LocalDateTime.now();
                if (existingRequest.getSafeAt() == null) {
                    existingRequest.setSafeAt(now);
                }
                List<Assignment> openAssignments = assignmentRepository.findAllByRescueRequestIdAndStatusIn(
                        existingRequest.getId(),
                        List.of(AssignmentStatus.ACCEPTED, AssignmentStatus.ASSIGNED));
                if (!openAssignments.isEmpty()) {
                    for (Assignment assignment : openAssignments) {
                        boolean wasAccepted = assignment.getStatus() == AssignmentStatus.ACCEPTED;
                        assignment.setStatus(AssignmentStatus.CANCELED);
                        assignment.setNotes("Người dân đã xác nhận an toàn");
                        if (wasAccepted) {
                            assignment.setCompletedAt(now);
                            if (assignment.getDistanceMeters() == null) {
                                assignment.setDistanceMeters(0.0);
                            }
                            teamLocationTrackService.finishTracking(
                                    assignment.getCampaignTeamId(),
                                    assignment.getId());
                            rescueEventProducer.publishRescueCanceledEvent(new RescueCanceledEvent(
                                    assignment.getId(),
                                    existingRequest.getId(),
                                    assignment.getCampaignTeamId(),
                                    "Người dân đã xác nhận an toàn",
                                    Instant.now()));
                        }
                    }
                    assignmentRepository.saveAll(openAssignments);
                }
            }
        }

        RescueRequest updatedRescueRequest = rescueRequestRepository.save(existingRequest);
        SOSResponse response = buildSOSResponse(
                updatedRescueRequest,
                "UPDATED",
                null,
                null,
                resolveRadiusMeters(updatedRescueRequest)
        );

        sosEventProducer.publishSOSEvent(response);
        BusinessLog.afterCommit(log, "event=sos_updated service=dispatch-service rescueRequestId={} status={}", updatedRescueRequest.getId(), updatedRescueRequest.getStatus());
        return response;
    }

    @Transactional
    public boolean updateSOSByAI(AIEvaluationNotificationResponse event) {
        RescueRequest existingRequest = rescueRequestRepository.findById(event.requestId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu cứu hộ"));

        existingRequest.setAiEvaluation(event.evaluate());
        existingRequest.setEmergencyLevel(EmergencyLevel.valueOf(event.emergencyLevel()));
        existingRequest.getMapPoint().setAddress(event.address());

        rescueRequestRepository.save(existingRequest);
        BusinessLog.afterCommit(log, "event=sos_ai_evaluation_applied service=dispatch-service rescueRequestId={}", existingRequest.getId());
        return true;
    }

    private Integer resolveRadiusMeters(RescueRequest request) {
        if (request.getMapPoint() != null && request.getMapPoint().getLocationId() != null) {
            return locationRepository.findById(request.getMapPoint().getLocationId())
                    .map(Location::getRadiusMeters)
                    .orElse(5000);
        }
        return 5000;
    }

    private SOSResponse buildSOSResponse(
            RescueRequest request,
            String eventType,
            Double fallbackLat,
            Double fallbackLng,
            Integer radiusMeters
    ) {
        Point location = request.getMapPoint() != null ? request.getMapPoint().getLocation() : null;
        Double latitude = location != null ? location.getY() : fallbackLat;
        Double longitude = location != null ? location.getX() : fallbackLng;

        return SOSResponse.builder()
                .eventType(eventType)
                .id(request.getId())
                .code(request.getCode())
                .reporterPhone(request.getReporterPhone())
                .emergencyLevel(request.getEmergencyLevel() != null ? request.getEmergencyLevel().name() : null)
                .content(request.getContent())
                .status(request.getStatus() != null ? request.getStatus().name() : null)
                .source(request.getSource() != null ? request.getSource().name() : null)
                .latitude(latitude)
                .longitude(longitude)
                .radiusMeters(radiusMeters)
                .build();
    }
}
