package com.housingplatform.shared.api;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.util.Locale;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the pictures bundled with the confirmed sponsors list ({@code seed/media/<company>/}):
 * company logos and photos collected from the companies' own pages. They ship inside the
 * application, like the marketplace sample illustrations, so they need no upload storage.
 */
@RestController
@RequestMapping("/api/v1/public/seed-media")
@Tag(name = "Seed media", description = "Pictures bundled with the confirmed sponsors list")
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class PublicSeedMediaController {

    @GetMapping("/{company:[a-z0-9-]+}/{file:[A-Za-z0-9][A-Za-z0-9._-]*}")
    @Operation(summary = "A bundled logo or photo of a confirmed sponsor")
    public ResponseEntity<Resource> picture(
            @PathVariable String company, @PathVariable String file) {
        String name = file.toLowerCase(Locale.ROOT);
        MediaType type =
                name.endsWith(".png")
                        ? MediaType.IMAGE_PNG
                        : name.endsWith(".webp")
                                ? MediaType.parseMediaType("image/webp")
                                : name.endsWith(".jpg") || name.endsWith(".jpeg")
                                        ? MediaType.IMAGE_JPEG
                                        : null;
        // Only raster pictures are bundled; anything else is not served from here.
        if (type == null || file.contains("..")) return ResponseEntity.notFound().build();
        Resource r = new ClassPathResource("seed/media/" + company + "/" + file);
        if (!r.exists()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                .body(r);
    }
}
