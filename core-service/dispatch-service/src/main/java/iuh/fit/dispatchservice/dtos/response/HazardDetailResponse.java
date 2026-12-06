package iuh.fit.dispatchservice.dtos.response;

import iuh.fit.dispatchservice.enums.HazardStatus;
import iuh.fit.dispatchservice.enums.HazardType;

import java.util.List;
import java.util.UUID;

public record HazardDetailResponse(
        UUID id,
        String code,
        HazardType hazardType,
        String reporterPhone,
        String description,
        List<String> imageUrls,
        HazardStatus status,
        Integer radiusMeters,
        int resolveVoteCount,
        boolean hasVotedResolved
) implements MapPointDetailResInterface {}
