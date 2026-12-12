package com.housingplatform.reservation.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.media.dto.OrganizationMediaReviewedEvent;
import com.housingplatform.media.dto.OrganizationMediaUploadedEvent;
import com.housingplatform.reservation.domain.SponsorshipReservation;

/**
 * Exhibitor portal emails: the invitation after payment, the team notice when an exhibitor uploads
 * media, and the outcome of a media review. Failures are logged only.
 */
public interface ExhibitorMailService {

    /** The set-password invitation; with a null token the user already has a password. */
    void sendInvite(SponsorshipReservation r, Organization org, User user, String token);

    void onUploaded(OrganizationMediaUploadedEvent e);

    void onReviewed(OrganizationMediaReviewedEvent e);
}
