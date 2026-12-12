package com.housingplatform.construction.service;

import com.housingplatform.construction.domain.BillOfQuantities;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.Material;
import com.housingplatform.construction.domain.MaterialInventory;
import com.housingplatform.construction.domain.MaterialOrder;
import com.housingplatform.construction.domain.ProjectTeamMember;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Central object-level authorization for the construction module.
 *
 * <p>Every by-id read and every mutation in the construction services goes through this guard. A
 * caller who may not see a resource gets {@link ResourceNotFoundException} (404), never a 403, so
 * ids cannot be probed for existence.
 *
 * <p>Project access: admin / super-admin, OR the caller's organization owns the project ({@code
 * realEstateCompanyId}), OR the caller is the project manager, OR the caller is an ACTIVE {@link
 * ProjectTeamMember} of the project. Phases, usage, BoQs and project-bound inventory inherit the
 * owning project's rule. Material orders are additionally visible to the supplier organization the
 * order was placed with.
 */
public interface ConstructionAccessGuard {

    boolean isAdmin();

    UUID currentUserId();

    Optional<UUID> currentOrganizationId();

    /** True when the caller's organization is {@code organizationId}. */
    boolean isCurrentOrganization(UUID organizationId);

    boolean canAccessProject(ConstructionProject project);

    /** Loads a project the caller may access, or throws not-found. */
    ConstructionProject requireProject(UUID projectId);

    /**
     * Throws not-found for {@code resource}/{@code id} unless the caller may access the project.
     */
    void checkProject(ConstructionProject project, String resource, Object id);

    /** Same as {@link #checkProject} for entities that only carry the project id. */
    void checkProjectId(UUID projectId, String resource, Object id);

    boolean canAccessProjectId(UUID projectId);

    /**
     * Ids of every project the caller can access (organization-owned, managed, or team member).
     * Used to scope list endpoints that are not keyed by a single project. Not meaningful for
     * admins, who are unscoped; callers check {@link #isAdmin()} first.
     */
    Set<UUID> accessibleProjectIds();

    /**
     * Project-bound inventory follows project access. Warehouse inventory (no projectId) has no
     * owning organization or user recorded on the entity, so there is no sane way to scope it: it
     * is admin-only.
     */
    boolean canAccessInventory(MaterialInventory inventory);

    void checkInventory(MaterialInventory inventory);

    /**
     * Buyer side of an order: project access when the order is tied to a project, otherwise only
     * the user who placed it (orders carry no buyer organization).
     */
    boolean isOrderBuyer(MaterialOrder order);

    /** Supplier side of an order: the caller's organization is the order's supplier. */
    boolean isOrderSupplier(MaterialOrder order);

    boolean canAccessOrder(MaterialOrder order);

    void checkOrder(MaterialOrder order, Object id);

    /**
     * A BoQ bound to a project follows project access. A property-only BoQ is accessible to the
     * organization that owns the property or the property's agent. A BoQ with neither is
     * admin-only.
     */
    boolean canAccessBoQ(BillOfQuantities boq);

    boolean canAccessProperty(UUID propertyId);

    /** Ids of properties owned by the caller's organization or where the caller is the agent. */
    Set<UUID> accessiblePropertyIds();

    /**
     * Catalog writes are limited to the owning supplier organization (or admin). Materials created
     * before ownership was keyed by organization stored the creating user's id in {@code
     * supplierId}; that user keeps write access to them.
     */
    boolean canManageMaterial(Material material);

    void checkMaterialOwner(Material material);
}
