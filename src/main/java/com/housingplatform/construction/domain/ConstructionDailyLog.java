package com.housingplatform.construction.domain;

import com.housingplatform.shared.domain.BaseAuditEntity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** One day on a construction site: weather, people, work done, delays and incidents. */
@Entity
@Table(
        name = "construction_daily_logs",
        uniqueConstraints = {@UniqueConstraint(columnNames = {"project_id", "log_date"})})
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ConstructionDailyLog extends BaseAuditEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private ConstructionProject project;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Weather weather;

    @Column(name = "workers_on_site")
    private Integer workersOnSite;

    @Column(name = "work_done", columnDefinition = "TEXT", nullable = false)
    private String workDone;

    @Column(columnDefinition = "TEXT")
    private String delays;

    @Column(columnDefinition = "TEXT")
    private String incidents;

    @Column(columnDefinition = "TEXT")
    private String visitors;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(name = "author_id")
    private UUID authorId;

    public enum Weather {
        SUNNY,
        CLOUDY,
        RAINY,
        STORMY,
        WINDY,
        HOT,
        COLD
    }
}
