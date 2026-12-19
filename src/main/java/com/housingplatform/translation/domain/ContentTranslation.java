package com.housingplatform.translation.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * The Amharic of one piece of text a person typed in English (a title, a description, an address).
 * The English is the key; {@code sourceHash} makes it unique per language. It waits as {@link
 * Status#PENDING} until a machine translates it, and an admin can correct it.
 */
@Entity
@Table(
        name = "content_translation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uq_content_translation",
                        columnNames = {"locale", "source_hash"}))
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ContentTranslation extends BaseEntity {

    public enum Status {
        PENDING,
        DONE,
        FAILED
    }

    public enum Origin {
        MACHINE,
        ADMIN
    }

    @Column(nullable = false, length = 8)
    private String locale;

    @Column(name = "source_hash", nullable = false, length = 64)
    private String sourceHash;

    @Column(name = "source_text", nullable = false, columnDefinition = "TEXT")
    private String sourceText;

    @Column(name = "translated_text", columnDefinition = "TEXT")
    private String translatedText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private Status status = Status.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private Origin origin = Origin.MACHINE;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;
}
