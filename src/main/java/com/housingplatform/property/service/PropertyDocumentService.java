package com.housingplatform.property.service;

import com.housingplatform.property.domain.PropertyDocument;
import com.housingplatform.property.dto.DocumentFile;
import com.housingplatform.property.dto.DocumentUpload;
import com.housingplatform.property.dto.PropertyDocumentResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

/**
 * Official property documents. Sellers (the listing's agent, a super agent of its company, or an
 * admin) upload and manage them; admins verify them; buyers see verified ones only.
 */
public interface PropertyDocumentService {

    /**
     * The listing, when the caller manages it: an admin, the listing's agent, or a super agent of
     * the listing's company. Anyone else is refused.
     */
    com.housingplatform.property.domain.Property requireManaged(java.util.UUID propertyId);

    // ---- seller (or admin)

    List<PropertyDocumentResponse> listForManager(UUID propertyId);

    PropertyDocumentResponse upload(UUID propertyId, MultipartFile file, DocumentUpload details);

    void delete(UUID propertyId, UUID documentId);

    DocumentFile fileForManager(UUID propertyId, UUID documentId) throws IOException;

    // ---- admin

    Page<PropertyDocumentResponse> adminList(PropertyDocument.DocumentStatus status, Pageable page);

    /** The list as the website's table asks for it: search, a filter per field, sort, page. */
    Page<PropertyDocumentResponse> adminList(java.util.Map<String, String> params);

    PropertyDocumentResponse verify(UUID adminUserId, UUID documentId, String note);

    PropertyDocumentResponse reject(UUID adminUserId, UUID documentId, String note);

    DocumentFile fileForAdmin(UUID documentId) throws IOException;

    // ---- buyers (verified documents only)

    List<PropertyDocumentResponse> verified(UUID propertyId);

    DocumentFile verifiedFile(UUID propertyId, UUID documentId) throws IOException;
}
