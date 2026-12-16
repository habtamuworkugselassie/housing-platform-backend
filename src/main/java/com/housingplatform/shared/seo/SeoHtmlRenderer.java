package com.housingplatform.shared.seo;

import com.housingplatform.shared.dto.SeoLink;
import java.util.Map;

/** Writes a {@link SeoPage} as a small, complete HTML document for crawlers. */
public final class SeoHtmlRenderer {
    private SeoHtmlRenderer() {}

    public static String render(SeoPage p) {
        String desc = p.getDescription() == null ? "" : p.getDescription();
        String metaDesc = desc.length() > 200 ? desc.substring(0, 197) + "..." : desc;
        String robots =
                p.isIndexable()
                        ? "index, follow, max-image-preview:large, max-snippet:-1"
                        : "noindex, follow";
        StringBuilder b = new StringBuilder(2048);
        b.append("<!DOCTYPE html>\n<html lang=\"")
                .append(esc(p.getLocale()))
                .append("\">\n<head>\n<meta charset=\"utf-8\">\n");
        b.append("<title>").append(esc(p.getTitle())).append("</title>\n");
        b.append("<meta name=\"description\" content=\"").append(esc(metaDesc)).append("\">\n");
        b.append("<meta name=\"robots\" content=\"").append(robots).append("\">\n");
        if (p.getCanonical() != null)
            b.append("<link rel=\"canonical\" href=\"")
                    .append(esc(p.getCanonical()))
                    .append("\">\n");
        for (Map.Entry<String, String> a : p.getAlternates().entrySet()) {
            b.append("<link rel=\"alternate\" hreflang=\"")
                    .append(esc(a.getKey()))
                    .append("\" href=\"")
                    .append(esc(a.getValue()))
                    .append("\">\n");
        }
        b.append(
                "<meta property=\"og:type\" content=\"website\">\n<meta property=\"og:site_name\" content=\"Ethio Build Connect\">\n");
        b.append("<meta property=\"og:title\" content=\"")
                .append(esc(p.getTitle()))
                .append("\">\n");
        b.append("<meta property=\"og:description\" content=\"")
                .append(esc(metaDesc))
                .append("\">\n");
        if (p.getCanonical() != null)
            b.append("<meta property=\"og:url\" content=\"")
                    .append(esc(p.getCanonical()))
                    .append("\">\n");
        if (p.getImageUrl() != null) {
            b.append("<meta property=\"og:image\" content=\"")
                    .append(esc(p.getImageUrl()))
                    .append("\">\n");
            b.append("<meta name=\"twitter:card\" content=\"summary_large_image\">\n");
        }
        for (String ld : p.getJsonLd())
            b.append("<script type=\"application/ld+json\">")
                    .append(ld.replace("<", "\\u003c"))
                    .append("</script>\n");
        b.append("</head>\n<body>\n<main>\n");
        b.append("<h1>")
                .append(esc(p.getHeading() != null ? p.getHeading() : p.getTitle()))
                .append("</h1>\n");
        if (p.getIntro() != null && !p.getIntro().isBlank())
            b.append("<p>").append(esc(p.getIntro())).append("</p>\n");
        if (!p.getFacts().isEmpty()) {
            b.append("<ul>\n");
            for (String f : p.getFacts()) b.append("<li>").append(esc(f)).append("</li>\n");
            b.append("</ul>\n");
        }
        if (!p.getLinks().isEmpty()) {
            b.append("<ul>\n");
            for (SeoLink l : p.getLinks()) {
                b.append("<li><a href=\"")
                        .append(esc(l.url()))
                        .append("\">")
                        .append(esc(l.label()))
                        .append("</a>");
                if (l.summary() != null) b.append(" - ").append(esc(l.summary()));
                b.append("</li>\n");
            }
            b.append("</ul>\n");
        }
        if (p.getImageUrl() != null)
            b.append("<img src=\"")
                    .append(esc(p.getImageUrl()))
                    .append("\" alt=\"")
                    .append(esc(p.getTitle()))
                    .append("\">\n");
        b.append("</main>\n</body>\n</html>\n");
        return b.toString();
    }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
