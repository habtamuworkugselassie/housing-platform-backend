package com.housingplatform.admin.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

/** How typed content is translated. One row, edited under Settings > Translations. */
@Entity
@Table(name = "content_translation_settings")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class ContentTranslationSettings extends BaseEntity {

    /** One {@code code=Name} per line, for example {@code am=Amharic}. */
    @Column(nullable = false, columnDefinition = "TEXT")
    @Builder.Default
    private String languages = "am=Amharic";

    /** Translate a record as soon as it is created or edited. */
    @Column(name = "translate_on_save", nullable = false)
    @Builder.Default
    private boolean translateOnSave = true;

    /** Translate text that has no translation yet while the page that shows it is loading. */
    @Column(name = "translate_on_read", nullable = false)
    @Builder.Default
    private boolean translateOnRead = true;
}
