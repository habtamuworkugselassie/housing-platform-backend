package com.housingplatform.outreach.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** A PDF uploaded for one contact (e.g. a proposal pre-filled for that organization). */
@Entity
@Table(name = "outreach_attachment")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class OutreachAttachment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contact_id")
    private OutreachContact contact;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(nullable = false)
    private long size;

    /** Plain byte[] (no @Lob): Hibernate maps it to bytea on Postgres, not a large object. */
    @Column(nullable = false, columnDefinition = "BYTEA")
    private byte[] data;
}
