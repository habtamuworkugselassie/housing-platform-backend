package com.housingplatform.outreach.service;

import com.housingplatform.outreach.domain.OutreachContact;
import com.housingplatform.outreach.domain.OutreachTemplate;
import com.housingplatform.outreach.domain.TemplateKey;
import com.housingplatform.outreach.dto.RenderedTemplate;
import java.util.Map;

/**
 * Fills a template's {{placeholders}} for one contact and appends the signature and the opt-out
 * line, so neither can be forgotten in an edited template.
 */
public interface OutreachTemplateRenderer {

    OutreachProperties props();

    /** Portal registration link for this contact's language and role. */
    String registerUrl(OutreachContact c);

    RenderedTemplate render(OutreachTemplate template, OutreachContact c, String firstSubject);

    Map<String, String> values(OutreachContact c, String firstSubject);

    static TemplateKey effectiveKey(OutreachContact c) {
        if (c.getTemplateKey() != null && !c.getTemplateKey().isBlank()) {
            try {
                return TemplateKey.valueOf(c.getTemplateKey());
            } catch (IllegalArgumentException ignored) {
                // fall through to sector mapping
            }
        }
        return TemplateKey.forSector(c.getSector());
    }
}
