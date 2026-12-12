package com.housingplatform.market.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.*;

/** Whether an organization wants automatic tender invitations, and for which extra categories. */
@Entity
@Table(name = "tender_bidder_prefs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenderBidderPrefs {
    @Id
    @Column(name = "organization_id")
    private UUID organizationId;

    @Column(name = "auto_invite", nullable = false)
    @Builder.Default
    private boolean autoInvite = true;

    /** Comma-separated category ids the organization opted in to, beyond those it lists in. */
    @Column(name = "category_ids", columnDefinition = "TEXT")
    private String categoryIds;

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();

    public List<UUID> categories() {
        if (categoryIds == null || categoryIds.isBlank()) return List.of();
        return Arrays.stream(categoryIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(UUID::fromString)
                .toList();
    }
}
