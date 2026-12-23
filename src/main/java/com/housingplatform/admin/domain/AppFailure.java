package com.housingplatform.admin.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * One thing that went wrong on a phone, as the app reported it while debugging was switched on: a
 * request that failed or an error in the app itself. It holds what the app asked and what came
 * back, never what was typed or sent.
 */
@Entity
@Table(
        name = "app_failure",
        indexes = {
            @Index(name = "idx_app_failure_occurred", columnList = "occurred_at"),
            @Index(name = "idx_app_failure_install", columnList = "install_id")
        })
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class AppFailure extends BaseEntity {

    /** When it happened on the phone (UTC). */
    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    /** What the app called it, for example REQUEST or APP. The app names its own kinds. */
    @Column(nullable = false, length = 32)
    private String kind;

    @Column(length = 8)
    private String method;

    /** The address asked, without the host. */
    @Column(length = 512)
    private String path;

    /** The answer's code; null when no answer came. */
    private Integer status;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(columnDefinition = "TEXT")
    private String message;

    /** More of the same: a stack trace, the answer's text. */
    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "app_version", length = 64)
    private String appVersion;

    @Column(name = "app_build", length = 32)
    private String appBuild;

    @Column(length = 32)
    private String platform;

    @Column(name = "os_version", length = 255)
    private String osVersion;

    @Column(length = 16)
    private String language;

    /** A random name the app gave this install, so one phone's failures can be read together. */
    @Column(name = "install_id", length = 64)
    private String installId;
}
