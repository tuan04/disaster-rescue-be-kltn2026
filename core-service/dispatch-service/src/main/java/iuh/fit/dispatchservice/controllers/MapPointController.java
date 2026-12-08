package iuh.fit.dispatchservice.controllers;

import iuh.fit.common.response.ApiResponse;
import iuh.fit.common.response.PageResponse;
import iuh.fit.dispatchservice.dtos.request.*;
import iuh.fit.dispatchservice.dtos.response.*;
import iuh.fit.dispatchservice.enums.EmergencyLevel;
import iuh.fit.dispatchservice.enums.RequestSource;
import iuh.fit.dispatchservice.services.MapPointService;
import iuh.fit.dispatchservice.services.RescueService;
import iuh.fit.dispatchservice.utils.VoterKeyResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;


@RestController
@RequestMapping("/api/v1/map-points")
@RequiredArgsConstructor
public class MapPointController {
    private final MapPointService mapPointService;
    private final RescueService queryService;
    private final VoterKeyResolver voterKeyResolver;

    @GetMapping
    public ResponseEntity<ApiResponse<List<MapPointRes>>> getAllMapPoints(
            @ModelAttribute MapPointFilterRequest filter
    ) {
        return ResponseEntity.ok(ApiResponse.success(mapPointService.getAllMapPoints(filter)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<MapPointDetailResponse>> getDetail(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            HttpServletRequest httpRequest
    ) {
        String voterKey = voterKeyResolver.resolve(jwt, deviceId, httpRequest);
        return ResponseEntity.ok(ApiResponse.success(mapPointService.getDetail(id, voterKey)));
    }

    @GetMapping("/strategic-points")
    public ResponseEntity<ApiResponse<PageResponse<MapPointDetailResponse>>> getStrategicPoints(
            @PageableDefault(page = 0, size = 10) Pageable pageable,
            @ModelAttribute StrategicPointsFilter filter
    ) {
        Page<MapPointDetailResponse> page = mapPointService.findStrategicPoints(filter, pageable);
        return ResponseEntity.ok(ApiResponse.success(PageResponse.from(page)));
    }

    @GetMapping("/rescue-requests-pending")
    public ResponseEntity<ApiResponse<PageResponse<MapPointDetailResponse>>> getPendingRescueRequests(
            @RequestParam(required = false) EmergencyLevel emergencyLevel,
            @RequestParam(required = false) RequestSource source,
            @PageableDefault(page = 0, size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        Page<MapPointDetailResponse> page = mapPointService.getPendingRescueRequests(emergencyLevel, source, pageable);
        return ResponseEntity.ok(ApiResponse.success(
                PageResponse.from(page),
                "Lấy danh sách yêu cầu cứu hộ chờ xử lý thành công"
        ));
    }

    @PostMapping("/warehouses")
    public ResponseEntity<ApiResponse<MapPointDetailResponse>> createWarehouseMapPoint(
            @Valid @RequestBody CreateWarehouseRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.createWarehouseMapPoint(request, extractActorId(jwt), extractActorRole(jwt)),
                "Tạo điểm kho cứu trợ thành công"
        ));
    }

    @PatchMapping("/warehouses/{id}")
    public ResponseEntity<ApiResponse<WarehouseDetailResponse>> updateWarehouse(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateWarehouseRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.updateWarehouse(id, request, extractActorId(jwt), extractActorRole(jwt)),
                "Cập nhật thông tin kho thành công"
        ));
    }


    @PostMapping("/safe-points")
    public ResponseEntity<ApiResponse<MapPointDetailResponse>> createSafeMapPoint(
            @Valid @RequestBody CreateSafePointRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.createSafeMapPoint(request, extractActorId(jwt), extractActorRole(jwt)),
                "Tạo điểm an toàn thành công"
        ));
    }

    @PatchMapping("/safe-points/{id}")
    public ResponseEntity<ApiResponse<SafePointDetailResponse>> updateSafePoint(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSafePointRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.updateSafePoint(id, request, extractActorId(jwt), extractActorRole(jwt)),
                "Cập nhật điểm an toàn thành công"
        ));
    }


    @PostMapping(value = "/hazard-reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MapPointDetailResponse>> createHazardReports(
            @ModelAttribute @Valid CreateHazardReportRequest request,
            @RequestParam(value = "images", required = false) List<MultipartFile> images,
            @AuthenticationPrincipal Jwt jwt
    ) {
        UUID reporterId = jwt == null
                ? null
                : UUID.fromString(jwt.getClaimAsString("id"));
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.createHazardReport(request, images, reporterId),
                "Báo cáo hiểm họa thành công"
        ));
    }

    @PatchMapping(value = "/hazard-reports/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<HazardDetailResponse>> updateHazardReportWithImages(
            @PathVariable UUID id,
            @ModelAttribute @Valid UpdateHazardReportRequest request,
            @RequestParam(value = "images", required = false) List<MultipartFile> images,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.updateHazardReport(id, request, images, extractActorId(jwt), extractActorRole(jwt)),
                "Cập nhật báo cáo hiểm họa thành công"
        ));
    }

    @PatchMapping(value = "/hazard-reports/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<HazardDetailResponse>> updateHazardReportJson(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateHazardReportRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.updateHazardReport(id, request, null, extractActorId(jwt), extractActorRole(jwt)),
                "Cập nhật báo cáo hiểm họa thành công"
        ));
    }

    @PatchMapping("/hazard-reports/{id}/resolve")
    public ResponseEntity<ApiResponse<HazardDetailResponse>> resolveHazardReport(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ResolveHazardReportRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.resolveHazardReport(id, request, extractActorId(jwt), extractActorRole(jwt)),
                "Đã xác nhận khắc phục điểm nguy hiểm"
        ));
    }

    private UUID extractActorId(Jwt jwt) {
        if (jwt == null) {
            return null;
        }
        String idClaim = jwt.getClaimAsString("id");
        return (idClaim != null && !idClaim.isBlank()) ? UUID.fromString(idClaim) : null;
    }

    private String extractActorRole(Jwt jwt) {
        return jwt != null ? jwt.getClaimAsString("role") : null;
    }

    @PostMapping("/hazard-reports/{id}/resolve-votes")
    public ResponseEntity<ApiResponse<HazardDetailResponse>> voteHazardResolved(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            HttpServletRequest httpRequest
    ) {
        String voterKey = voterKeyResolver.resolve(jwt, deviceId, httpRequest);
        return ResponseEntity.ok(ApiResponse.success(
                mapPointService.voteHazardResolved(id, voterKey),
                "Ghi nhận xác nhận đã hết nguy hiểm thành công"
        ));
    }

    @GetMapping("sos-requests")
    public ResponseEntity<ApiResponse<PageResponse<RescueRequestListResponse>>> getRequests(
            @Valid @ModelAttribute RescueRequestFilterRequest request,
            @PageableDefault(page = 0, size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        PageResponse<RescueRequestListResponse> response = queryService.getRequests(request, pageable.getPageNumber(), pageable.getPageSize());

        return ResponseEntity.ok(
                ApiResponse.success(
                        response,
                        "Lấy danh sách yêu cầu cứu hộ thành công"
                )
        );
    }

}
