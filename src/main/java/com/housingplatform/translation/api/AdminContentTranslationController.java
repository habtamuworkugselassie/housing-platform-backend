package com.housingplatform.translation.api;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentList;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentSaveRequest;
import com.housingplatform.translation.service.ContentTranslationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    @GetMapping
    @Operation(summary = "Typed content and its translation, newest first")
    public ResponseEntity<ContentList> list(
            @RequestParam(defaultValue = "am") String locale,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return ResponseEntity.ok(translations.list(locale, status, q));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Correct a translation; an empty one sends it back to the machine")
    public ResponseEntity<ContentEntry> save(
            @PathVariable UUID id, @RequestBody ContentSaveRequest request) {
        return ResponseEntity.ok(translations.save(id, request.translation()));
    }
}
