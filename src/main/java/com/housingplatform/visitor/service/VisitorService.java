package com.housingplatform.visitor.service;

import com.housingplatform.exhibition.domain.ExhibitionInterest;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.visitor.domain.VisitorRegistration.Status;
import com.housingplatform.visitor.domain.VisitorRegistration.VisitorType;
import com.housingplatform.visitor.dto.VisitorDtos.AdminRow;
import com.housingplatform.visitor.dto.VisitorDtos.Badge;
import com.housingplatform.visitor.dto.VisitorDtos.RegisterRequest;
import com.housingplatform.visitor.dto.VisitorDtos.Stats;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface VisitorService {

    /** A badge code as printed on the badge or embedded in its QR link. */
    Pattern CODE = Pattern.compile("(EBC-[A-Z0-9]{6})", Pattern.CASE_INSENSITIVE);

    Badge register(RegisterRequest r);

    /**
     * A "visitor" interest registration becomes a badge too. The lead form has no name field, so
     * the company (else the email's local part) stands in until the visitor edits it; the visitor
     * type follows the organization type they chose.
     */
    Badge registerFromLead(ExhibitionInterest lead);

    /** Every "visitor" lead that has no badge yet gets one; returns how many were created. */
    int backfillFromLeads();

    long publicCount();

    Badge badge(String code);

    byte[] qrPng(String code, int size);

    Page<AdminRow> search(String q, Status status, VisitorType type, Pageable pageable);

    Stats stats();

    /** Marks a badge as used at the door. Accepts the code or the full badge URL a camera reads. */
    AdminRow checkIn(String raw, String by);

    AdminRow setStatus(UUID id, Status status);

    void resend(UUID id);

    String exportCsv();

    static String extractCode(String raw) {
        if (raw == null) throw new BusinessException("Badge code is required");
        Matcher m = CODE.matcher(raw.trim());
        if (m.find()) return m.group(1).toUpperCase(Locale.ROOT);
        String bare = raw.trim().toUpperCase(Locale.ROOT).replace(" ", "");
        if (bare.matches("[A-Z0-9]{6}")) return "EBC-" + bare;
        throw new BusinessException("That does not look like a badge code");
    }
}
