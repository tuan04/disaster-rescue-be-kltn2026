package iuh.fit.dispatchservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

@Entity
@Table(
        name = "hazard_resolve_votes",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_hazard_resolve_vote_hazard_voter",
                        columnNames = {"hazard_id", "voter_key"}
                )
        },
        indexes = {
                @Index(name = "idx_hazard_resolve_votes_hazard_id", columnList = "hazard_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HazardResolveVote {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hazard_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_hazard_resolve_vote_hazard"))
    private HazardReport hazardReport;

    @Column(name = "voter_key", nullable = false, length = 128)
    private String voterKey;

    @Column(name = "created_at", updatable = false, nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }
}
