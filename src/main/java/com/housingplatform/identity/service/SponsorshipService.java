package com.housingplatform.identity.service;

import com.housingplatform.identity.dto.*;
import com.housingplatform.identity.dto.AdminAssignSponsorshipRequest;
import jakarta.annotation.Nullable;
import java.util.List;
import java.util.UUID;

public interface SponsorshipService {
    // Sponsorship package management (admin only)
    SponsorshipResponse createSponsorship(CreateSponsorshipRequest request);

    SponsorshipResponse getSponsorshipById(UUID id);

    List<SponsorshipResponse> getAllSponsorships();

    List<SponsorshipResponse> getActiveSponsorships();

    SponsorshipResponse updateSponsorship(UUID id, UpdateSponsorshipRequest request);

    void deleteSponsorship(UUID id);

    // Sponsorship application management
    SponsorshipApplicationResponse applyForSponsorship(
            UUID organizationId, SponsorshipApplicationRequest request);

    /**
     * Creates a pending sponsorship application when someone registers exhibition interest on the
     * public page (organization may still be {@code PENDING_APPROVAL}). Used for exhibitors
     * (selected package) and visitors (a default active package is chosen by the caller for admin
     * queue linkage). Idempotent when a pending application already exists for the organization
     * (returns existing).
     */
    SponsorshipApplicationResponse createPendingApplicationForExhibitionInterest(
            UUID organizationId, UUID sponsorshipId, String registrantMessage, String interestType);

    SponsorshipApplicationResponse getApplicationById(UUID id);

    List<SponsorshipApplicationResponse> getApplicationsByOrganization(UUID organizationId);

    List<SponsorshipApplicationResponse> getAllApplications();

    List<SponsorshipApplicationResponse> getPendingApplications();

    SponsorshipApplicationResponse approveApplication(UUID id, String notes);

    /**
     * A paid reservation grants the package outright: any pending application of the organization
     * is cancelled, an approved one for this package is created (or kept when it already exists),
     * and the organization becomes publicly listed.
     */
    SponsorshipApplicationResponse grantFromReservation(
            UUID organizationId, UUID sponsorshipId, String notes);

    /**
     * A reservation request files a pending application for its package (or re-points the pending
     * one when the package changes); approval waits until the reservation is paid in full.
     */
    SponsorshipApplicationResponse applyFromReservation(
            UUID organizationId, UUID sponsorshipId, String notes, java.math.BigDecimal amount);

    /** A cancelled reservation withdraws the pending application it filed. */
    void cancelPendingFromReservation(UUID organizationId, String notes);

    SponsorshipApplicationResponse verifyOrganizationForApplication(UUID id);

    SponsorshipApplicationResponse verifyUserForApplication(
            UUID id, @Nullable ProvisionOrganizationPrimaryUserRequest provisionRequest);

    SponsorshipApplicationResponse rejectApplication(UUID id, String reason);

    void cancelApplication(UUID id);

    /**
     * Admin: assign an organization to a sponsorship (create application, optionally auto-approve).
     */
    SponsorshipApplicationResponse assignOrganizationToSponsorship(
            AdminAssignSponsorshipRequest request);

    /**
     * Get organizations with currently active (approved, within date range) sponsorship. Public,
     * for landing page carousel.
     */
    List<SponsoredOrganizationResponse> getActiveSponsoredOrganizations();

    /**
     * Get organizations with EXCLUSIVE sponsorship only. Public, for splash screen and hero
     * section.
     */
    List<SponsoredOrganizationResponse> getExclusiveOrganizations();

    /**
     * The sponsors whose logo is shown on the opening screen of the website and the app: the top
     * levels only (EXCLUSIVE and PLATINUM, which older records call PREMIUM), the highest level
     * first. Public.
     */
    List<SponsoredOrganizationResponse> getSplashOrganizations();
}
