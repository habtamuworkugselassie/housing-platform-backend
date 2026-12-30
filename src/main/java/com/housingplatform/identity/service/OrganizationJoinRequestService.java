package com.housingplatform.identity.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationJoinRequest;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.JoinRequestResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Requests by a signed-in user to join an existing approved company, and the company admin's
 * decision on them. While a request is pending the applicant is read-only (enforced by {@code
 * PendingMembershipFilter}); approval activates full membership, rejection unlinks them.
 */
public interface OrganizationJoinRequestService {

    /**
     * Records a pending request for {@code user} to join {@code organization} as {@code role} and
     * notifies the company's admins. The caller has already linked the user to the company for
     * reading and set the role.
     */
    OrganizationJoinRequest raise(User user, Organization organization, User.UserRole role);

    /** The join requests of a company, for its own admin. */
    List<JoinRequestResponse> listForCompany(UUID organizationId, boolean pendingOnly);

    /** Every company's requests in one status, newest first, for the platform admins. */
    List<JoinRequestResponse> listByStatus(OrganizationJoinRequest.Status status);

    /** The company admin approves a pending request: the applicant becomes an active member. */
    JoinRequestResponse approve(UUID requestId);

    /** The company admin rejects a pending request: the applicant is unlinked from the company. */
    JoinRequestResponse reject(UUID requestId, String note);

    /** The applicant withdraws their own pending request. */
    void withdraw(UUID requestId);

    /** The signed-in user's own pending request, if any. */
    Optional<JoinRequestResponse> myPendingRequest(UUID userId);
}
