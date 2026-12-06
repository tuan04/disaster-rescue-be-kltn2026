package iuh.fit.dispatchservice.utils;

import iuh.fit.dispatchservice.enums.HazardType;

import java.util.Map;

/**
 * Quy chuẩn chính sách bán kính ảnh hưởng, trọng số rủi ro và ngưỡng xác nhận hiện trường
 * theo từng loại điểm nguy hiểm.
 */
public final class HazardPolicyUtils {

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

    public static final double FALLBACK_RADIUS_METERS = 50.0;
    public static final double FALLBACK_SEVERITY_WEIGHT = 40.0;
    public static final double OBSERVATION_BUFFER_METERS = 150.0;

    private HazardPolicyUtils() {
    }

    public static int resolveEffectiveRadiusMeters(HazardType hazardType, Integer customRadiusMeters) {
        if (customRadiusMeters != null && customRadiusMeters > 0) {
            return customRadiusMeters;
        }
        double radius = hazardType == null
                ? FALLBACK_RADIUS_METERS
                : DEFAULT_HAZARD_RADIUS.getOrDefault(hazardType, FALLBACK_RADIUS_METERS);
        return (int) Math.round(radius);
    }

    public static double resolveSeverityWeight(HazardType hazardType) {
        if (hazardType == null) {
            return FALLBACK_SEVERITY_WEIGHT;
        }
        return HAZARD_SEVERITY_WEIGHT.getOrDefault(hazardType, FALLBACK_SEVERITY_WEIGHT);
    }

    public static double resolveLeaderConfirmRadiusMeters(HazardType hazardType, Integer customRadiusMeters) {
        return resolveEffectiveRadiusMeters(hazardType, customRadiusMeters) + OBSERVATION_BUFFER_METERS;
    }
}
