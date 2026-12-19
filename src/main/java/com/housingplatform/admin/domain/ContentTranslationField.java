package com.housingplatform.admin.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * A kind of text the public pages read: a field of a response (title, description, city). It is
 * recorded the first time it is seen, on or off by a guess from its name, and an admin decides.
 */
@Entity
@Table(
        name = "content_translation_field",
        uniqueConstraints =
                @UniqueConstraint(name = "uq_content_translation_field", columnNames = "name"))
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ContentTranslationField extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false)
    private boolean enabled;

    /** A value this field held when it was first seen, so an admin can tell what it is. */
    @Column(name = "sample_text", columnDefinition = "TEXT")
    private String sampleText;
}
