package com.housingplatform.identity.domain;

import com.housingplatform.shared.seo.PublicPaths;
import jakarta.persistence.PrePersist;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Gives a new company the name its public address uses ({@code /directory/developers/<slug>}): its
 * name in URL form, with -2, -3... when another company already has it. A slug is kept when the
 * company is renamed, so a published address keeps working.
 */
@Component
public class OrganizationSlugListener {

    private final JdbcTemplate jdbc;

    public OrganizationSlugListener(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PrePersist
    public void assign(Organization o) {
        if (o.getSlug() != null && !o.getSlug().isBlank()) return;
        String base = PublicPaths.slugify(o.getName());
        String slug = base;
        for (int n = 2; taken(slug); n++) slug = base + "-" + n;
        o.setSlug(slug);
    }

    private boolean taken(String slug) {
        Integer c =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM organizations WHERE slug = ?", Integer.class, slug);
        return c != null && c > 0;
    }
}
