package com.housingplatform.translation.api;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import com.housingplatform.translation.dto.UiTranslationDtos.Entry;
import com.housingplatform.translation.dto.UiTranslationDtos.SaveRequest;
import com.housingplatform.translation.service.UiTranslationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Settings > Translations in the admin portal. */
@RestController
@RequestMapping("/api/v1/admin/translations")
@Tag(name = "Admin - Translations", description = "The site's own text in other languages")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminUiTranslationController {

    private final UiTranslationService translations;

    @GetMapping
    @Operation(summary = "Every translation saved for a language")
    public ResponseEntity<List<Entry>> list(@RequestParam(defaultValue = "am") String locale) {
        return ResponseEntity.ok(translations.list(locale));
    }

    @PutMapping
    @Operation(summary = "Save the translation of a sentence; an empty one removes it")
    public ResponseEntity<Entry> save(@RequestBody SaveRequest request) {
        Entry saved = translations.save(request.locale(), request.source(), request.translation());
        return saved == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(saved);
    }
}
