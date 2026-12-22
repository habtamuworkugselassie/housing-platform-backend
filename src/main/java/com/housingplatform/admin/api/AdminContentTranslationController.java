package com.housingplatform.admin.api;

import com.housingplatform.admin.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentList;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentSaveRequest;
import com.housingplatform.admin.dto.ContentTranslationDtos.FieldEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.FieldRequest;
import com.housingplatform.admin.dto.ContentTranslationDtos.SettingsEntry;
import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.admin.service.ContentTranslationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Settings > Translations in the admin portal: the Amharic of what people typed. */
@RestController
@RequestMapping("/api/v1/admin/content-translations")
@Tag(name = "Admin - Translations", description = "Typed content in other languages")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
public class AdminContentTranslationController {

    private final ContentTranslationService translations;
    private final ContentTranslationConfig config;

    @GetMapping
    @Operation(summary = "One page of typed content and its translation, newest first")
    public ResponseEntity<ContentList> list(
            @RequestParam(defaultValue = "am") String locale,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 25) Pageable page) {
        return ResponseEntity.ok(translations.list(locale, status, origin, q, page));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Correct a translation; an empty one sends it back to the machine")
    public ResponseEntity<ContentEntry> save(
            @PathVariable UUID id, @RequestBody ContentSaveRequest request) {
        return ResponseEntity.ok(translations.save(id, request.translation()));
    }

    @GetMapping("/settings")
    @Operation(summary = "The languages, and when the machine is asked")
    public ResponseEntity<SettingsEntry> settings() {
        return ResponseEntity.ok(config.settings());
    }

    @PutMapping("/settings")
    @Operation(summary = "Change the languages and when the machine is asked")
    public ResponseEntity<SettingsEntry> saveSettings(@RequestBody SettingsEntry settings) {
        SettingsEntry saved = config.saveSettings(settings);
        // A language just added starts with what the switched-on fields already hold.
        translations.queueExistingSoon();
        return ResponseEntity.ok(saved);
    }

    @GetMapping("/fields")
    @Operation(summary = "Every kind of text the public pages read, and whether it is translated")
    public ResponseEntity<List<FieldEntry>> fields() {
        return ResponseEntity.ok(config.fields());
    }

    @PutMapping("/fields/{name}")
    @Operation(summary = "Switch the translation of a kind of text on or off")
    public ResponseEntity<FieldEntry> setField(
            @PathVariable String name, @RequestBody FieldRequest request) {
        FieldEntry field = config.setField(name, request.enabled());
        // Switched on: what the field already holds is translated, not only what is saved next.
        if (field.enabled()) translations.queueExistingSoon();
        return ResponseEntity.ok(field);
    }

    @GetMapping("/progress")
    @Operation(
            summary =
                    "How many texts wait, are translated or failed; the screen asks while a run goes on")
    public ResponseEntity<Map<String, Long>> progress() {
        return ResponseEntity.ok(translations.progress());
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Ask the machine again for one text, and say why if it cannot")
    public ResponseEntity<ContentEntry> retry(@PathVariable UUID id) {
        return ResponseEntity.ok(translations.retry(id));
    }

    @PostMapping("/retry")
    @Operation(summary = "Ask the machine again for everything that waits or could not be done")
    public ResponseEntity<Map<String, Integer>> retryAll() {
        return ResponseEntity.accepted().body(Map.of("again", translations.retryAll()));
    }

    @PostMapping("/run")
    @Operation(
            summary =
                    "Queue what the switched-on fields hold today and ask the machine for"
                            + " everything that waits")
    public ResponseEntity<Map<String, Long>> run() {
        translations.queueExisting();
        translations.translateSoon();
        // Everything that waits, not only what was queued just now: the run goes on until none is.
        return ResponseEntity.accepted().body(Map.of("waiting", translations.waiting()));
    }
}
