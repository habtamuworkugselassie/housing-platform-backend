package com.housingplatform.identity.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * What a company changed in its own registration details (its name, kind, registration numbers and
 * documents): the trail the admins review. Written when the company saves, never changed.
 */
@Entity
@Table(name = "organization_details_changes")
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
public class OrganizationDetailsChange extends BaseEntity {

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    /** The attributes that changed, comma separated, as the entity names them. */
    @Column(name = "changed_fields", nullable = false, length = 500)
    private String changedFields;

    /** JSON: attribute to what it was. */
    @Column(name = "previous_values", columnDefinition = "TEXT")
    private String previousValues;

    /** JSON: attribute to what it became. */
    @Column(name = "new_values", columnDefinition = "TEXT")
    private String newValues;

    @Column(name = "changed_by_user_id")
    private UUID changedByUserId;
}
