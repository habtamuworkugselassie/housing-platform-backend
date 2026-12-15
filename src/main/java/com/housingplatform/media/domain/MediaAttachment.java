package com.housingplatform.media.domain;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.property.domain.Property;
import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "media_attachments")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class MediaAttachment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id")
    private Property property;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id")
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "listing_id")
    private MarketListing listing;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tender_id")
    private Tender tender;

    /** A picture or video of a building itself (not of one of its units). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id")
    private com.housingplatform.property.domain.Building building;

    @Column(name = "image_url")
    private String imageUrl;

    @Basic(fetch = FetchType.LAZY)
    @Column(name = "file_data", columnDefinition = "BYTEA")
    private byte[] fileData;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "file_name", length = 255)
    private String fileName;

    private String caption;

    @Column(nullable = false)
    private Integer displayOrder;

    @Column(nullable = false)
    @Builder.Default
    private Boolean isPrimary = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "media_kind", nullable = false, length = 50)
    @Builder.Default
    private MediaKind mediaKind = MediaKind.IMAGE;

    /** Exhibitor uploads wait for an admin; admin uploads and legacy rows are approved. */
    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false, length = 20)
    @Builder.Default
    private ReviewStatus reviewStatus = ReviewStatus.APPROVED;

    @Column(name = "review_note", columnDefinition = "TEXT")
    private String reviewNote;

    public boolean isApproved() {
        return reviewStatus == null || reviewStatus == ReviewStatus.APPROVED;
    }

    public enum ReviewStatus {
        PENDING,
        APPROVED,
        REJECTED
    }

    public boolean hasFileData() {
        return fileData != null && fileData.length > 0;
    }

    public enum MediaKind {
        IMAGE,
        VIDEO,
        LOGO,
        /** A downloadable file such as a drawing, design or brochure attached to a listing. */
        DOCUMENT
    }
}
