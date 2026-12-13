package iuh.fit.dispatchservice.repositories;

import iuh.fit.dispatchservice.entity.HazardResolveVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.UUID;

public interface HazardResolveVoteRepository extends JpaRepository<HazardResolveVote, UUID> {

    boolean existsByHazardReport_IdAndVoterKey(UUID hazardId, String voterKey);

    long countByHazardReport_Id(UUID hazardId);

    @Modifying
    @Query(value = """
            INSERT INTO hazard_resolve_votes (id, hazard_id, voter_key, created_at)
            VALUES (:id, :hazardId, :voterKey, :createdAt)
            ON CONFLICT (hazard_id, voter_key) DO NOTHING
            """, nativeQuery = true)
    int insertVoteIgnoreConflict(
            @Param("id") UUID id,
            @Param("hazardId") UUID hazardId,
            @Param("voterKey") String voterKey,
            @Param("createdAt") LocalDateTime createdAt
    );
}
