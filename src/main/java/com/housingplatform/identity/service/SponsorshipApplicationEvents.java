package com.housingplatform.identity.service;

import java.util.UUID;

/**
 * What happens to a sponsorship application that its reservation has to follow. Published inside
 * the transaction that changes the application and handled synchronously, so both records change
 * together or not at all.
 */
public final class SponsorshipApplicationEvents {

    private SponsorshipApplicationEvents() {}

    /** The application was approved: the organization now holds the package. */
    public record Approved(UUID applicationId) {}

    /** An approved or pending application was cancelled, rejected or superseded. */
    public record Withdrawn(UUID applicationId) {}
}
