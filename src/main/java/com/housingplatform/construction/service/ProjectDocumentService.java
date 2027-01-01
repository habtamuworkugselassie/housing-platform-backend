package com.housingplatform.construction.service;

import com.housingplatform.construction.domain.ProjectDocument;
import com.housingplatform.construction.dto.ProjectDocumentResponse;
import com.housingplatform.property.dto.DocumentFile;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

/**
 * A construction project's plans, permits, contracts, reports and site photos. Files are kept in
 * the private uploads folder and read only through {@link #file}, which checks project access.
 */
public interface ProjectDocumentService {

    /** Every version, newest first within each name. */
    List<ProjectDocumentResponse> getDocuments(UUID projectId);

    /** A file with the name of an earlier one becomes its next version. */
    ProjectDocumentResponse upload(
            UUID projectId,
            MultipartFile file,
            String name,
            String description,
            ProjectDocument.DocumentType type,
            UUID phaseId);

    DocumentFile file(UUID projectId, UUID documentId) throws IOException;

    /** Deletes one version; the one before it becomes the latest. */
    void delete(UUID projectId, UUID documentId);
}
