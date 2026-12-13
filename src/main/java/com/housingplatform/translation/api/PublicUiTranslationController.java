package com.housingplatform.translation.api;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import com.housingplatform.translation.service.UiTranslationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The translations admins typed, as the site loads them: English sentence to its translation. */
@RestController
@RequestMapping("/api/v1/public/translations")
@Tag(name = "Translations", description = "The site's own text in other languages")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class PublicUiTranslationController {

    private final UiTranslationService translations;

    @GetMapping("/{locale}")
    @Operation(summary = "English sentence to its translation, for one language")
    public ResponseEntity<Map<String, String>> dictionary(@PathVariable String locale) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(1, TimeUnit.MINUTES).cachePublic())
                .body(translations.dictionary(locale));
    }
}
