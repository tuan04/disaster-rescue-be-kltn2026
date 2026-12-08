package iuh.fit.dispatchservice.repositories;

import iuh.fit.dispatchservice.entity.MapPoint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface MapPointRepository extends JpaRepository<MapPoint, UUID> {

    @Modifying
    @Query(value = """
            UPDATE map_points mp
            SET location_id = :locationId
            FROM locations l
            WHERE l.id = :locationId
              AND mp.location_id IS NULL
              AND mp.location IS NOT NULL
              AND l.boundary IS NOT NULL
              AND ST_Covers(l.boundary, mp.location) = true
            """, nativeQuery = true)
    int assignLocationToUnassignedPointsWithinBoundary(@Param("locationId") UUID locationId);

}
