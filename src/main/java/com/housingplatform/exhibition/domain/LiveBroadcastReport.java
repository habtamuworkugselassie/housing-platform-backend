package com.housingplatform.exhibition.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A viewer's report that a live broadcast, or its replay, is objectionable. An admin reviews it and
 * either ends the broadcast or dismisses the report.
 */
@Entity
@Table(name = "live_broadcast_report")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class LiveBroadcastReport extends BaseEntity {

    @Column(name = "broadcast_id", nullable = false)
    private UUID broadcastId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Reason reason;

    @Column(length = 1000)
    private String details;

    /** The signed-in account behind the report; null when the viewer was not signed in. */
    @Column(name = "reporter_user_id")
    private UUID reporterUserId;

    @Column(name = "reporter_ip", length = 64)
    private String reporterIp;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReportStatus status;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolution_note", length = 500)
    private String resolutionNote;

    public enum Reason {
        INAPPROPRIATE,
        HARASSMENT,
        SCAM_OR_FRAUD,
        ILLEGAL,
        OTHER
    }

    public enum ReportStatus {
        OPEN,
        /** The broadcast was taken down because of it. */
        ACTIONED,
        /** Reviewed, and nothing was wrong. */
        DISMISSED
    }
}
