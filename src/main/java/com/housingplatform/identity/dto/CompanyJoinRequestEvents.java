package com.housingplatform.identity.dto;

import java.util.List;
import java.util.UUID;

/**
 * A user asked to join an existing company. Published by the identity module; the notification
 * module writes one notification for each of the company's own admins (its real-estate super agent
 * or its primary contact), so they can approve or reject it in their workspace. The identity module
 * resolves the recipients because it knows who a company's admins are; the notification module just
 * delivers.
 */
public final class CompanyJoinRequestEvents {
    private CompanyJoinRequestEvents() {}

    /**
     * @param adminUserIds the company's own admin accounts to notify
     * @param requestId the join request
     * @param organizationId the company being joined
     * @param companyName its name, for the message
     * @param applicantName who asked to join
     * @param actorUserId the applicant (never notified of their own action)
     */
    public record Raised(
            List<UUID> adminUserIds,
            UUID requestId,
            UUID organizationId,
            String companyName,
            String applicantName,
            UUID actorUserId) {}
}
