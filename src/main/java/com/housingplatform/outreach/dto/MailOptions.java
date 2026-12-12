package com.housingplatform.outreach.dto;

public record MailOptions(
        boolean includePackages,
        boolean attachBrochure,
        boolean attachSponsorship,
        boolean attachAgreement) {
    /** First email: package table in the body, brochure, package sheet and agreement attached. */
    public static MailOptions firstEmail() {
        return new MailOptions(true, true, true, true);
    }

    public static MailOptions followUp() {
        return new MailOptions(false, false, false, false);
    }
}
