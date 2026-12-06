package iuh.fit.dispatchservice.services;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.common.exception.ErrorCode;
import iuh.fit.dispatchservice.dtos.projection.HazardSpatialProjection;
import iuh.fit.dispatchservice.dtos.response.RouteResponse;
import iuh.fit.dispatchservice.entity.RescueRequest;
import iuh.fit.dispatchservice.repositories.HazardReportRepository;
import iuh.fit.dispatchservice.utils.HazardPolicyUtils;
import lombok.extern.slf4j.Slf4j;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.LineString;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class RouteService {
    // ~610m - 670m tại vĩ độ Việt Nam, luôn bao phủ trọn hành lang 500m quanh mọi đỉnh tuyến đường
    private static final double BOUNDING_BOX_MARGIN_DEGREES = 0.006;

    private final RestClient goongRestClient;
    private final RescueService rescueService;
    private final HazardReportRepository hazardReportRepository;
    private final RouteSafetyEngine routeSafetyEngine;
    private final String apiKey;

    public RouteService(
            RestClient.Builder restClientBuilder,
            RescueService rescueService,
            HazardReportRepository hazardReportRepository,
            RouteSafetyEngine routeSafetyEngine,
            @Value("${goong.base-url:https://rsapi.goong.io}") String baseUrl,
            @Value("${goong.api-key:}") String apiKey) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.goongRestClient = restClientBuilder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.rescueService = rescueService;
        this.hazardReportRepository = hazardReportRepository;
        this.routeSafetyEngine = routeSafetyEngine;
        this.apiKey = apiKey;
    }

    public RouteResponse getRoute(Double startLat, Double startLng, UUID requestId, String vehicle) {
        final String finalVehicle = (vehicle == null) ? "car" : vehicle.trim().toLowerCase();

        RescueRequest rescueRequest = rescueService.getRescueRequest(requestId);
        if (rescueRequest.getMapPoint() == null || rescueRequest.getMapPoint().getLocation() == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy vị trí yêu cầu cứu hộ");
        }

        double endLat = rescueRequest.getMapPoint().getLocation().getY();
        double endLng = rescueRequest.getMapPoint().getLocation().getX();

        String origin = startLat + "," + startLng;
        String destination = endLat + "," + endLng;

        // 1. Gọi Goong API trước để lấy toàn bộ tuyến đường ứng viên (kể cả tuyến đường vòng)
        RouteResponse goongResponse;
        try {
            goongResponse = goongRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v2/direction")
                            .queryParam("origin", origin)
                            .queryParam("destination", destination)
                            .queryParam("vehicle", finalVehicle)
                            .queryParam("alternatives", "true")
                            .queryParam("api_key", apiKey)
                            .build())
                    .retrieve()
                    .body(RouteResponse.class);
        } catch (Exception e) {
            log.error("event=route_lookup_failed service=dispatch-service rescueRequestId={} errorType={}",
                    requestId, e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.BAD_GATEWAY, "Không thể tìm tuyến đường từ dịch vụ bản đồ.");
        }

        if (goongResponse == null || goongResponse.routes() == null || goongResponse.routes().isEmpty()) {
            log.warn("event=route_lookup_empty service=dispatch-service rescueRequestId={}", requestId);
            return RouteResponse.builder()
                    .routes(Collections.emptyList())
                    .hazards(Collections.emptyList())
                    .build();
        }

        // 2. Giải mã hình học chi tiết (steps[].polyline) của từng tuyến và tính Bounding Box bao trùm TẤT CẢ tuyến
        List<RouteResponse.RouteDto> candidateRoutes = goongResponse.routes();
        List<LineString> candidateGeometries = new ArrayList<>(candidateRoutes.size());
        Envelope routeEnvelope = new Envelope(startLng, endLng, startLat, endLat);

        for (RouteResponse.RouteDto route : candidateRoutes) {
            LineString lineString = routeSafetyEngine.buildRouteLineString(route);
            candidateGeometries.add(lineString);
            if (lineString != null && !lineString.isEmpty()) {
                routeEnvelope.expandToInclude(lineString.getEnvelopeInternal());
            }
        }

        double minLng = routeEnvelope.getMinX() - BOUNDING_BOX_MARGIN_DEGREES;
        double maxLng = routeEnvelope.getMaxX() + BOUNDING_BOX_MARGIN_DEGREES;
        double minLat = routeEnvelope.getMinY() - BOUNDING_BOX_MARGIN_DEGREES;
        double maxLat = routeEnvelope.getMaxY() + BOUNDING_BOX_MARGIN_DEGREES;

        // 3. Truy vấn PostGIS trong Bounding Box thực tế của toàn bộ tuyến đường ứng viên
        List<HazardSpatialProjection> activeHazards = hazardReportRepository.findActiveHazardsInBoundingBox(
                minLng, minLat, maxLng, maxLat);

        // 4. Chấm điểm rủi ro và sắp xếp tuyến an toàn nhất lên đầu
        RouteSafetyEngine.SafetyEvaluationResult evaluation = routeSafetyEngine.evaluateAndSelectSafestRoute(
                candidateRoutes,
                candidateGeometries,
                activeHazards
        );

        List<RouteResponse.RouteHazardDto> hazardDtos = evaluation.relevantHazards().stream()
                .map(h -> RouteResponse.RouteHazardDto.builder()
                        .id(h.getId())
                        .hazardType(h.getHazardType())
                        .latitude(h.getLatitude())
                        .longitude(h.getLongitude())
                        .radiusMeters(HazardPolicyUtils.resolveEffectiveRadiusMeters(
                                h.getHazardType(), h.getRadiusMeters()))
                        .build())
                .toList();

        log.info("event=route_lookup_completed service=dispatch-service rescueRequestId={} routeCount={} scannedHazards={} corridorHazards={}",
                requestId, evaluation.routes().size(), activeHazards.size(), hazardDtos.size());
        return RouteResponse.builder()
                .routes(evaluation.routes())
                .hazards(hazardDtos)
                .build();
    }
}
