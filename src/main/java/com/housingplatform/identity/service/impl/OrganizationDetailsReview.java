package com.housingplatform.identity.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationDetailsChange;
import com.housingplatform.identity.domain.OrganizationDocumentReviewStatus;
import com.housingplatform.identity.repository.OrganizationDetailsChangeRepository;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.security.UserContext;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * A company may change every detail it has; what the admins vouch for goes back to them. When a
 * company (not an admin) changes its name, kind, a registration number or a registration document,
 * the document's review returns to PENDING, the change is kept with what was there before, and the
 * admins are told (the owner, 2026-12-25).
 */
@Component
@Slf4j
@RequiredArgsConstructor
class OrganizationDetailsReview {

    private final OrganizationDetailsChangeRepository changes;
    private final ApplicationEventPublisher events;
    private final ObjectMapper json;

    /** The details an admin's approval stands for, as they are now. */
    Map<String, String> reviewed(Organization o) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("name", o.getName());
        m.put("type", o.getType() == null ? null : o.getType().name());
        m.put("registrationNumber", o.getRegistrationNumber());
        m.put("businessRegistrationNumber", o.getBusinessRegistrationNumber());
        m.put("businessRegistration", o.getBusinessRegistration());
        m.put("licenseNumber", o.getLicenseNumber());
        m.put("license", o.getLicense());
        m.put("vatNumber", o.getVatNumber());
        m.put("vatRegistration", o.getVatRegistration());
        m.put("tinNumber", o.getTinNumber());
        m.put("tinRegistration", o.getTinRegistration());
        return m;
    }

    /**
     * Compares with what was there {@code before} the company saved. Nothing changed: nothing
     * happens. Call after the organization is saved, inside its transaction.
     */
    void afterCompanyChange(Organization o, Map<String, String> before) {
        Map<String, String> now = reviewed(o);
        Map<String, String> was = new LinkedHashMap<>();
        Map<String, String> became = new LinkedHashMap<>();
        now.forEach(
                (field, value) -> {
                    if (!Objects.equals(blankToNull(before.get(field)), blankToNull(value))) {
                        was.put(field, before.get(field));
                        became.put(field, value);
                    }
                });
        if (became.isEmpty()) return;

        if (touches(
                became,
                "registrationNumber",
                "businessRegistrationNumber",
                "businessRegistration")) {
            o.setBusinessRegistrationReviewStatus(OrganizationDocumentReviewStatus.PENDING);
            o.setBusinessRegistrationReviewComment(null);
        }
        if (touches(became, "licenseNumber", "license")) {
            o.setLicenseReviewStatus(OrganizationDocumentReviewStatus.PENDING);
            o.setLicenseReviewComment(null);
        }
        if (touches(became, "vatNumber", "vatRegistration")) {
            o.setVatRegistrationReviewStatus(OrganizationDocumentReviewStatus.PENDING);
            o.setVatRegistrationReviewComment(null);
        }
        if (touches(became, "tinNumber", "tinRegistration")) {
            o.setTinRegistrationReviewStatus(OrganizationDocumentReviewStatus.PENDING);
            o.setTinRegistrationReviewComment(null);
        }

        String fields = String.join(", ", became.keySet());
        OrganizationDetailsChange saved =
                changes.save(
                        OrganizationDetailsChange.builder()
                                .organizationId(o.getId())
                                .changedFields(fields)
                                .previousValues(write(was))
                                .newValues(write(became))
                                .changedByUserId(UserContext.getCurrentUserIdOrNull())
                                .build());
        log.info("Organization {} changed its reviewed details: {}", o.getId(), fields);
        events.publishEvent(
                AdminAlert.about(
                        saved,
                        "A company changed its registration details",
                        o.getName() + " changed: " + fields + ". Review and approve them.",
                        "/admin/organizations"));
    }

    private static boolean touches(Map<String, String> changed, String... fields) {
        for (String f : fields) {
            if (changed.containsKey(f)) return true;
        }
        return false;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String write(Map<String, String> values) {
        try {
            return json.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            return values.toString();
        }
    }
}
