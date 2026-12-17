package com.housingplatform.shared.api;

import com.housingplatform.shared.seo.SeoHtmlRenderer;
import com.housingplatform.shared.seo.SeoPage;
import com.housingplatform.shared.seo.SeoService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The web server sends search-engine and link-preview crawlers here (as {@code /seo-proxy/<path>})
 * for every public page: they get the page's own title, description, canonical, alternates and body
 * text as plain HTML, without having to run the app. Everything is decided by {@link SeoService}.
 */
@RestController
@RequestMapping("/seo-proxy")
@RequiredArgsConstructor
public class SocialSeoController {

    private final SeoService seo;

    @GetMapping(value = "/**", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> page(HttpServletRequest request) {
        SeoPage page = seo.resolve(request.getRequestURI()).orElse(null);
        if (page == null) {
            return ResponseEntity.status(404)
                    .contentType(MediaType.TEXT_HTML)
                    .body(
                            SeoHtmlRenderer.render(
                                    SeoPage.builder()
                                            .status(404)
                                            .title("Page not found")
                                            .description("")
                                            .indexable(false)
                                            .build()));
        }
        if (page.getRedirect() != null) {
            return ResponseEntity.status(301)
                    .header(HttpHeaders.LOCATION, page.getRedirect())
                    .build();
        }
        return ResponseEntity.status(page.getStatus())
                .contentType(MediaType.TEXT_HTML)
                .body(SeoHtmlRenderer.render(page));
    }
}
