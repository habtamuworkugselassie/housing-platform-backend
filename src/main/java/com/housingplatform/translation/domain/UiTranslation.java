package com.housingplatform.translation.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * One sentence of the site's own text in one language, as an admin typed it. The English sentence
 * is the key; {@code sourceHash} makes it unique per language.
 */
@Entity
@Table(
        name = "ui_translation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uq_ui_translation",
                        columnNames = {"locale", "source_hash"}))
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class UiTranslation extends BaseEntity {

    @Column(nullable = false, length = 8)
    private String locale;

    @Column(name = "source_hash", nullable = false, length = 64)
    private String sourceHash;

    @Column(name = "source_text", nullable = false, columnDefinition = "TEXT")
    private String sourceText;

    @Column(name = "translated_text", nullable = false, columnDefinition = "TEXT")
    private String translatedText;
}
