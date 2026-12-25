package com.housingplatform.property.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A property document a verification case rests on, with the fingerprint the file had when the case
 * was submitted: a file changed afterwards no longer matches.
 */
@Entity
@Table(name = "property_verification_documents")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class PropertyVerificationDocument extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "verification_id", nullable = false)
    private PropertyVerification verification;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_document_id", nullable = false)
    private PropertyDocument document;

    @Column(name = "doc_type", length = 50)
    private String docType;

    @Column(name = "sha256_hash", length = 64)
    private String sha256Hash;
}
