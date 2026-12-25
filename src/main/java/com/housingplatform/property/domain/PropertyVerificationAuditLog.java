package com.housingplatform.property.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** One change of a verification case's state. Written once; never changed or removed. */
@Entity
@Table(name = "property_verification_audit_logs")
@Getter
@NoArgsConstructor
@SuperBuilder
public class PropertyVerificationAuditLog extends BaseEntity {

    @Column(name = "verification_id", nullable = false, updatable = false)
    private UUID verificationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20, updatable = false)
    private PropertyVerification.Status fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20, updatable = false)
    private PropertyVerification.Status toStatus;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    /** ADMIN, SUPER_ADMIN, SELLER or SYSTEM. */
    @Column(name = "actor_role", length = 40, updatable = false)
    private String actorRole;

    /** Where an outside registry's answer is kept, when one was asked. */
    @Column(name = "provider_payload_ref", updatable = false)
    private String providerPayloadRef;

    @Column(columnDefinition = "TEXT", updatable = false)
    private String notes;
}
