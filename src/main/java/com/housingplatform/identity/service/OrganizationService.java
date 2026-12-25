package com.housingplatform.identity.service;

import com.housingplatform.identity.dto.AdminOrganizationCreateRequest;
import com.housingplatform.identity.dto.OrganizationDocumentReviewsPatchRequest;
import com.housingplatform.identity.dto.OrganizationLookupItem;
import com.housingplatform.identity.dto.OrganizationMediaItem;
import com.housingplatform.identity.dto.OrganizationRequest;
import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.dto.SupplierSubcategoryIdsRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

public interface OrganizationService {
    OrganizationResponse createOrganization(OrganizationRequest request);

    /** Create organization as admin; allows setting initial status (e.g. APPROVED). */
    OrganizationResponse createOrganizationAsAdmin(AdminOrganizationCreateRequest request);

    OrganizationResponse getOrganizationById(UUID id);

    /** The company whose public address ends in {@code slug}, with the same visibility as by id. */
    OrganizationResponse getOrganizationBySlug(String slug);

    /**
     * Load organization without marketplace visibility checks (e.g. internal enrichment). Prefer
     * {@link #getOrganizationById(UUID)} for API responses.
     */
    OrganizationResponse getOrganizationByIdUnrestricted(UUID id);

    /** Public lookup by registration number (e.g. footer base org). Empty if not found. */
    Optional<OrganizationResponse> getOrganizationByRegistrationNumber(String registrationNumber);

    /**
     * Evict caches that depend on organization visibility or listing (properties-by-org,
     * sponsorship).
     */
    void evictListingCachesForOrganization(UUID organizationId);

    OrganizationResponse getMyOrganization();

    OrganizationResponse getMyBank();

    List<OrganizationResponse> getAllOrganizations(String type, String status, String search);

    /**
     * List approved organizations by one or more types. Public, for marketplace listing.
     *
     * @param types comma-separated organization types (e.g. "BANK" or "CONSULTANT_ARCHITECT")
     */
    List<OrganizationResponse> getApprovedOrganizationsForMarketplace(
            String types, UUID subcategoryId);

    OrganizationResponse updateOrganization(UUID id, OrganizationRequest request);

    /** Update admin review status and comments for verification documents. Admin only. */
    OrganizationResponse patchOrganizationDocumentReviews(
            UUID id, OrganizationDocumentReviewsPatchRequest request);

    /**
     * Replace supplier subcategory assignments. Allowed for admin or the organization's primary
     * contact when the organization type is {@code SUPPLIER}.
     */
    OrganizationResponse updateOrganizationSupplierSubcategories(
            UUID organizationId, SupplierSubcategoryIdsRequest request);

    OrganizationResponse approveOrganization(UUID id);

    /** Marks (or unmarks) an organization as demonstration data; the public site badges it. */
    OrganizationResponse setSample(UUID id, boolean sample);

    OrganizationResponse rejectOrganization(UUID id, String reason);

    OrganizationResponse suspendOrganization(UUID id, String reason);

    /**
     * Re-activate a suspended organization and its cancelled sponsorship applications (admin only).
     */
    OrganizationResponse reactivateOrganization(UUID id);

    OrganizationResponse getMySupplier();

    OrganizationResponse uploadOrganizationMedia(
            UUID organizationId, List<MultipartFile> files, String mediaKind);

    ResponseEntity<byte[]> getOrganizationMediaFile(UUID organizationId, UUID attachmentId);

    OrganizationResponse deleteOrganizationMedia(UUID organizationId, UUID attachmentId);

    /** Admin: approve or reject an item an exhibitor uploaded. */
    OrganizationResponse reviewOrganizationMedia(
            UUID organizationId, UUID attachmentId, String status, String note);

    /** Admin: every organization media item still waiting for review, oldest first. */
    List<OrganizationMediaItem> listPendingOrganizationMedia();

    /**
     * The organization the signed-in user manages (primary contact, member, or super agent), with
     * unreviewed media included. Empty when the user has none.
     */
    Optional<OrganizationResponse> getCurrentUserOrganization();

    /** Public typeahead for the reservation and lead forms: id, name, city, type, status only. */
    List<OrganizationLookupItem> lookup(String q);

    /**
     * Public "is this already us?" check for the forms: exact name, contact email or phone. The
     * first match wins, email before phone before name. Empty when nothing matches.
     */
    Optional<OrganizationLookupItem> match(String name, String email, String phone);

    /**
     * Upload an organization document (e.g. business registration, license, VAT, TIN). Replaces
     * existing document if present. Allowed types: BUSINESS_REGISTRATION, LICENSE,
     * VAT_REGISTRATION, TIN_REGISTRATION.
     */
    /** Whether the signed-in account may manage this organization (its own, or an admin). */
    boolean canManage(UUID organizationId);

    /**
     * Puts an approved TIN in force. The certificate of the old TIN no longer proves anything: it
     * is set aside (its address is returned) and the TIN document waits for review again, so the
     * company's verification level falls until the new certificate is uploaded and checked.
     */
    String applyApprovedTin(UUID organizationId, String tin);

    /**
     * Stores a file the server made itself (a record from eTrade) as one of the company's
     * documents, waiting for review. Returns false, and stores nothing, when the company already
     * has that document: an upload is never replaced.
     */
    boolean attachGeneratedDocument(
            UUID organizationId, String documentType, MultipartFile file, String reviewComment);

    OrganizationResponse uploadOrganizationDocument(
            UUID organizationId, String documentType, MultipartFile file);
}
