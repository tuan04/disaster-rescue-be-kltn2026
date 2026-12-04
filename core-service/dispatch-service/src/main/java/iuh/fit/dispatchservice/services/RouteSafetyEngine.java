package iuh.fit.dispatchservice.services;

import iuh.fit.dispatchservice.dtos.projection.HazardSpatialProjection;
import iuh.fit.dispatchservice.dtos.response.RouteResponse;
import iuh.fit.dispatchservice.enums.HazardType;
import iuh.fit.dispatchservice.utils.PolylineUtils;
import lombok.extern.slf4j.Slf4j;
import org.locationtech.jts.geom.LineString;
import org.springframework.stereotype.Component;

import java.util.*;

@Slf4j
@Component
public class RouteSafetyEngine {

    public static final Map<HazardType, Double> DEFAULT_HAZARD_RADIUS = Map.of(
            HazardType.FALLEN_TREE, 40.0,
            HazardType.POWER_LINE_DOWN, 60.0,
            HazardType.FLOOD_DEEP, 120.0,
            HazardType.LANDSLIDE, 200.0
    );

    public static final Map<HazardType, Double> HAZARD_SEVERITY_WEIGHT = Map.of(
            HazardType.FALLEN_TREE, 25.0,
            HazardType.POWER_LINE_DOWN, 50.0,
            HazardType.FLOOD_DEEP, 70.0,
            HazardType.LANDSLIDE, 100.0
    );

    public static final double CORRIDOR_RADIUS_METERS = 500.0;

    public record SafetyEvaluationResult(
            List<RouteResponse.RouteDto> routes,
            List<HazardSpatialProjection> relevantHazards
    ) {
    }

    /**
     * Xây dựng hình học LineString bám sát mặt đường từ steps[].polyline.points;
     * fallback sang overview_polyline.points nếu không có steps chi tiết.
     */
    public LineString buildRouteLineString(RouteResponse.RouteDto route) {
        if (route == null) {
            return null;
        }
        List<String> stepPolylines = new ArrayList<>();
        if (route.legs() != null) {
            for (RouteResponse.LegDto leg : route.legs()) {
                if (leg != null && leg.steps() != null) {
                    for (RouteResponse.StepDto step : leg.steps()) {
                        if (step != null && step.polyline() != null && step.polyline().points() != null) {
                            stepPolylines.add(step.polyline().points());
                        }
                    }
                }
            }
        }
        String overviewPoints = route.overview_polyline() != null ? route.overview_polyline().points() : null;
        return PolylineUtils.decodeStepsToLineString(stepPolylines, overviewPoints);
    }

    public SafetyEvaluationResult evaluateAndSelectSafestRoute(
            List<RouteResponse.RouteDto> candidateRoutes,
            List<HazardSpatialProjection> hazards
    ) {
        if (candidateRoutes == null || candidateRoutes.isEmpty()) {
            return new SafetyEvaluationResult(Collections.emptyList(), Collections.emptyList());
        }

        List<LineString> geometries = new ArrayList<>(candidateRoutes.size());
        for (RouteResponse.RouteDto route : candidateRoutes) {
            geometries.add(buildRouteLineString(route));
        }
        return evaluateAndSelectSafestRoute(candidateRoutes, geometries, hazards);
    }

    public SafetyEvaluationResult evaluateAndSelectSafestRoute(
            List<RouteResponse.RouteDto> candidateRoutes,
            List<LineString> prebuiltGeometries,
            List<HazardSpatialProjection> hazards
    ) {
        if (candidateRoutes == null || candidateRoutes.isEmpty()) {
            return new SafetyEvaluationResult(Collections.emptyList(), Collections.emptyList());
        }

        List<HazardSpatialProjection> safeHazards = hazards != null ? hazards : Collections.emptyList();
        List<EvaluatedRoute> evaluatedRoutes = new ArrayList<>(candidateRoutes.size());

        for (int i = 0; i < candidateRoutes.size(); i++) {
            RouteResponse.RouteDto route = candidateRoutes.get(i);
            LineString lineString = (prebuiltGeometries != null && i < prebuiltGeometries.size())
                    ? prebuiltGeometries.get(i)
                    : buildRouteLineString(route);

            boolean validGeometry = lineString != null && !lineString.isEmpty();
            int hazardHitCount = 0;
            double riskScore = 0.0;

            if (validGeometry) {
                for (HazardSpatialProjection hazard : safeHazards) {
                    if (hazard == null || hazard.getLatitude() == null || hazard.getLongitude() == null) {
                        continue;
                    }
                    double dangerRadius = DEFAULT_HAZARD_RADIUS.getOrDefault(hazard.getHazardType(), 50.0);
                    double distance = PolylineUtils.calculateDistanceInMeters(
                            lineString, hazard.getLongitude(), hazard.getLatitude());

                    // Chỉ tính va chạm và điểm rủi ro cho các điểm thực sự xâm lấn vùng nguy hiểm
                    if (distance < dangerRadius) {
                        hazardHitCount++;
                        double weight = HAZARD_SEVERITY_WEIGHT.getOrDefault(hazard.getHazardType(), 40.0);
                        double intrusionRatio = (dangerRadius - distance) / dangerRadius; // (0, 1]
                        riskScore += weight * (1.0 + intrusionRatio);
                    }
                }
            }

            long durationSeconds = extractDurationSeconds(route);
            evaluatedRoutes.add(new EvaluatedRoute(
                    route,
                    lineString,
                    validGeometry,
                    hazardHitCount,
                    riskScore,
                    durationSeconds,
                    i
            ));
        }

        evaluatedRoutes.sort((r1, r2) -> {
            // 1. Tuyến có hình học hợp lệ luôn đứng trước tuyến bị lỗi/rỗng polyline
            if (r1.validGeometry != r2.validGeometry) {
                return r1.validGeometry ? -1 : 1;
            }

            // 2. Tuyến không va chạm điểm nguy hiểm nào luôn đứng trước tuyến có va chạm
            boolean r1Safe = r1.hazardHits == 0;
            boolean r2Safe = r2.hazardHits == 0;
            if (r1Safe != r2Safe) {
                return r1Safe ? -1 : 1;
            }

            // 3. Nếu cả hai đều an toàn tuyệt đối -> chọn tuyến nhanh hơn
            if (r1Safe) {
                int durationComp = Long.compare(r1.durationSeconds, r2.durationSeconds);
                return durationComp != 0 ? durationComp : Integer.compare(r1.originalIndex, r2.originalIndex);
            }

            // 4. Nếu cả hai đều có va chạm -> chọn tuyến có tổng điểm rủi ro (trọng số + mức xâm lấn) nhỏ hơn
            int riskComp = Double.compare(r1.riskScore, r2.riskScore);
            if (riskComp != 0) {
                return riskComp;
            }

            // 5. Tie-breaker: ít điểm va chạm hơn -> nhanh hơn -> giữ thứ tự gốc của Goong
            if (r1.hazardHits != r2.hazardHits) {
                return Integer.compare(r1.hazardHits, r2.hazardHits);
            }
            int durationComp = Long.compare(r1.durationSeconds, r2.durationSeconds);
            if (durationComp != 0) {
                return durationComp;
            }
            return Integer.compare(r1.originalIndex, r2.originalIndex);
        });

        EvaluatedRoute chosenRoute = evaluatedRoutes.get(0);
        log.info("event=safest_route_selected service=dispatch-service validGeometry={} hazardHits={} riskScore={} durationSeconds={} routeIndex={}",
                chosenRoute.validGeometry,
                chosenRoute.hazardHits,
                String.format("%.2f", chosenRoute.riskScore),
                chosenRoute.durationSeconds,
                chosenRoute.originalIndex);

        List<HazardSpatialProjection> corridorHazards = new ArrayList<>();
        if (chosenRoute.validGeometry) {
            for (HazardSpatialProjection hazard : safeHazards) {
                if (hazard == null || hazard.getLatitude() == null || hazard.getLongitude() == null) {
                    continue;
                }
                double distance = PolylineUtils.calculateDistanceInMeters(
                        chosenRoute.lineString, hazard.getLongitude(), hazard.getLatitude());
                if (distance <= CORRIDOR_RADIUS_METERS) {
                    corridorHazards.add(hazard);
                }
            }
        }

        List<RouteResponse.RouteDto> reorderedRoutes = evaluatedRoutes.stream()
                .map(EvaluatedRoute::route)
                .toList();

        return new SafetyEvaluationResult(reorderedRoutes, corridorHazards);
    }

    private static long extractDurationSeconds(RouteResponse.RouteDto route) {
        if (route == null || route.legs() == null || route.legs().isEmpty()) {
            return Long.MAX_VALUE;
        }
        long total = 0L;
        boolean hasValue = false;
        for (RouteResponse.LegDto leg : route.legs()) {
            if (leg != null && leg.duration() != null && leg.duration().value() != null) {
                total += leg.duration().value().longValue();
                hasValue = true;
            }
        }
        return hasValue ? total : Long.MAX_VALUE;
    }

    private record EvaluatedRoute(
            RouteResponse.RouteDto route,
            LineString lineString,
            boolean validGeometry,
            int hazardHits,
            double riskScore,
            long durationSeconds,
            int originalIndex
    ) {
    }
}
