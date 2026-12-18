package com.housingplatform.moderation.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * Someone telling the platform that something other people can see (a review, a live broadcast, a
 * listing, a company) should not be there. An admin reads it and acts on the thing itself; the
 * report is then marked resolved with a note. Both app stores require this of an app that shows
 * content written or broadcast by its users.
 */
@Entity
@Table(name = "content_reports")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ContentReport extends BaseEntity {

    /** What was reported. */
    public enum TargetType {
        REVIEW,
        LIVE_BROADCAST,
        PROPERTY,
        BUILDING,
        LISTING,
        TENDER,
        ORGANIZATION
    }

    public enum Reason {
        OFFENSIVE,
        SPAM,
        FRAUD,
        WRONG_INFORMATION,
        OTHER
    }

    public enum Status {
        OPEN,
        RESOLVED
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 32)
    private TargetType targetType;

    /** The record's id, slug or reference: whatever its address carries. */
    @Column(name = "target_id", nullable = false, length = 200)
    private String targetId;

    /** What it was called when reported, kept even if the record is later removed. */
    @Column(name = "target_title", length = 500)
    private String targetTitle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Reason reason;

    @Column(columnDefinition = "TEXT")
    private String details;

    /** The signed-in person who reported it; null for a visitor. */
    @Column(name = "reporter_user_id")
    private UUID reporterUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Builder.Default
    private Status status = Status.OPEN;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolution_note", columnDefinition = "TEXT")
    private String resolutionNote;
}
