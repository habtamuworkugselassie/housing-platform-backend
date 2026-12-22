package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.UiTranslationDtos.Entry;
import com.housingplatform.admin.dto.UiTranslationDtos.MachineAnswer;
import com.housingplatform.admin.dto.UiTranslationDtos.MachineRequest;
import com.housingplatform.admin.dto.UiTranslationDtos.SaveRequest;
import com.housingplatform.admin.service.UiTranslationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

    @PostMapping("/machine")
    @Operation(summary = "Send sentences with no translation to the machine, in the background")
    public ResponseEntity<MachineAnswer> machine(@RequestBody MachineRequest request) {
        return ResponseEntity.ok(
                translations.translateByMachine(request.locale(), request.sources()));
    }
}
