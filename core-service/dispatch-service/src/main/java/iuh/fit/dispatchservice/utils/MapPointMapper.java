package iuh.fit.dispatchservice.utils;

import iuh.fit.dispatchservice.dtos.response.*;
import iuh.fit.dispatchservice.entity.HazardReport;
import iuh.fit.dispatchservice.entity.RescueRequest;
import iuh.fit.dispatchservice.entity.SafePoint;
import iuh.fit.dispatchservice.entity.Warehouse;
import iuh.fit.dispatchservice.utils.HazardPolicyUtils;
import org.locationtech.jts.geom.Point;
import org.mapstruct.Mapper;
import org.mapstruct.Named;

@Mapper(componentModel = "spring")
public interface MapPointMapper {

    @Named("toLatitude")
    default double toLatitude(Point point) {
        return point == null ? 0 : point.getY();
    }

    @Named("toLongitude")
    default double toLongitude(Point point) {
        return point == null ? 0 : point.getX();
    }

    default HazardDetailResponse toResDTO(HazardReport hazard) {
        return toResDTO(hazard, false);
    }

    default HazardDetailResponse toResDTO(HazardReport hazard, boolean hasVotedResolved) {
        if (hazard == null) {
            return null;
        }
        return new HazardDetailResponse(
                hazard.getId(),
                hazard.getCode(),
                hazard.getHazardType(),
                hazard.getReporterPhone(),
                hazard.getDescription(),
                hazard.getImageUrls(),
                hazard.getStatus(),
                HazardPolicyUtils.resolveEffectiveRadiusMeters(
                        hazard.getHazardType(), hazard.getRadiusMeters()),
                hazard.getResolveVoteCount() != null ? hazard.getResolveVoteCount() : 0,
                hasVotedResolved
        );
    }

    RescueDetailResponse toResDTO(RescueRequest rescue);

    SafePointDetailResponse toResDTO(SafePoint safePoint);

    WarehouseDetailResponse toResDTO(Warehouse warehouse);
}
