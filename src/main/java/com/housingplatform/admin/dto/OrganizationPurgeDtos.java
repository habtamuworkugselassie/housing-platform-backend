package com.housingplatform.admin.dto;

import java.util.List;
import java.util.UUID;

/** Listing, previewing and deleting an organization together with everything linked to it. */
public final class OrganizationPurgeDtos {

    private OrganizationPurgeDtos() {}

    /** One row of the list the super admin picks from. */
    public record OrgRow(
            UUID id,
            String name,
            String type,
            String status,
            boolean sample,
            String registrationNumber,
            String source,
            String createdAt) {}

    /** What deleting touches in one table. */
    public record Affected(String table, String action, int rows) {}

    public record Preview(
            UUID id,
            String name,
            String status,
            boolean sample,
            boolean blocked,
            String blockedReason,
            int rowsDeleted,
            List<Affected> affected) {}

    public record Result(String name, int rowsDeleted, int rowsUnlinked, List<Affected> affected) {}
}
