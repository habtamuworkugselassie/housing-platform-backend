package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.ProjectDocument;
import com.housingplatform.construction.dto.ProjectDocumentResponse;
import com.housingplatform.construction.repository.ProjectDocumentRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.ProjectDocumentService;
import com.housingplatform.identity.domain.User;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.dto.DocumentFile;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class ProjectDocumentServiceImpl implements ProjectDocumentService {

    /** Drawings and site videos are larger than deeds; 50 MB still fits a phone upload. */
    static final long MAX_BYTES = 50L * 1024 * 1024;

    /** What a site office sends: PDFs, photos, Word and Excel files, short videos. */
    static final Set<String> ALLOWED_TYPES =
            Set.of(
                    "application/pdf",
                    "image/jpeg",
                    "image/png",
                    "image/webp",
                    "image/heic",
                    "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "video/mp4",
                    "video/quicktime");

    /** Under the uploads root but refused by the public uploads route. */
    static final String PRIVATE_DIR = "private/project-documents/";

    private final ProjectDocumentRepository documentRepository;
    private final MediaStorageService storage;
    private final ProjectWorkSupport support;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<ProjectDocumentResponse> getDocuments(UUID projectId) {
        accessGuard.requireProject(projectId);
        return respond(documentRepository.findAllVersionsByProjectId(projectId));
    }

    @Override
    public ProjectDocumentResponse upload(
            UUID projectId,
            MultipartFile file,
            String name,
            String description,
            ProjectDocument.DocumentType type,
            UUID phaseId) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Choose a file to upload");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new BusinessException("The file is larger than 50 MB");
        }
        String contentType =
                file.getContentType() == null
                        ? ""
                        : file.getContentType().toLowerCase(Locale.ROOT).trim();
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new BusinessException(
                    "Upload a PDF, a photo, a Word or Excel file, or an MP4 video");
        }
        String fileName = safeName(file.getOriginalFilename());
        String title = name == null || name.isBlank() ? fileName : name.trim();
        if (title.length() > 255) {
            title = title.substring(0, 255);
        }
        // A file with the name of one already there is its next version.
        List<ProjectDocument> versions =
                documentRepository.findVersionsByProjectIdAndName(projectId, title);
        versions.forEach(v -> v.setIsLatest(false));
        String url = storage.save(file, PRIVATE_DIR + project.getId());
        ProjectDocument doc =
                ProjectDocument.builder()
                        .project(project)
                        .phase(support.phaseIn(projectId, phaseId, false))
                        .name(title)
                        .description(
                                description == null || description.isBlank()
                                        ? null
                                        : description.trim())
                        .fileName(fileName)
                        .fileUrl(url)
                        .contentType(contentType)
                        .fileSize(file.getSize())
                        .documentType(type != null ? type : ProjectDocument.DocumentType.OTHER)
                        .uploadedBy(accessGuard.currentUserId())
                        .uploadedAt(LocalDateTime.now(ZoneOffset.UTC))
                        .versionNumber(
                                versions.isEmpty() ? 1 : versions.get(0).getVersionNumber() + 1)
                        .isLatest(true)
                        .build();
        return respond(List.of(documentRepository.save(doc))).get(0);
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentFile file(UUID projectId, UUID documentId) throws IOException {
        ProjectDocument doc = require(projectId, documentId);
        Path path = storage.resolveUploadPath(doc.getFileUrl());
        return new DocumentFile(
                path,
                doc.getFileName(),
                doc.getContentType() != null ? doc.getContentType() : "application/octet-stream",
                Files.size(path));
    }

    @Override
    public void delete(UUID projectId, UUID documentId) {
        ProjectDocument doc = require(projectId, documentId);
        documentRepository.delete(doc);
        if (Boolean.TRUE.equals(doc.getIsLatest())) {
            documentRepository.findVersionsByProjectIdAndName(projectId, doc.getName()).stream()
                    .filter(v -> !v.getId().equals(doc.getId()))
                    .findFirst()
                    .ifPresent(v -> v.setIsLatest(true));
        }
        try {
            storage.deleteByUrl(doc.getFileUrl());
        } catch (RuntimeException e) {
            log.warn("Could not delete project document file {}: {}", doc.getId(), e.getMessage());
        }
    }

    private ProjectDocument require(UUID projectId, UUID documentId) {
        accessGuard.requireProject(projectId);
        return documentRepository
                .findById(documentId)
                .filter(d -> d.getProject().getId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException("Document", documentId));
    }

    private static String safeName(String name) {
        if (name == null || name.isBlank()) {
            return "document";
        }
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\r\\n\"]", "");
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private List<ProjectDocumentResponse> respond(List<ProjectDocument> docs) {
        Map<UUID, User> users =
                support.usersById(docs.stream().map(ProjectDocument::getUploadedBy).toList());
        return docs.stream()
                .map(
                        d ->
                                ProjectDocumentResponse.builder()
                                        .id(d.getId())
                                        .projectId(d.getProject().getId())
                                        .phaseId(d.getPhase() != null ? d.getPhase().getId() : null)
                                        .phaseName(
                                                d.getPhase() != null
                                                        ? d.getPhase().getName()
                                                        : null)
                                        .name(d.getName())
                                        .description(d.getDescription())
                                        .documentType(d.getDocumentType())
                                        .fileName(d.getFileName())
                                        .contentType(d.getContentType())
                                        .fileSize(d.getFileSize())
                                        .versionNumber(d.getVersionNumber())
                                        .latest(Boolean.TRUE.equals(d.getIsLatest()))
                                        .uploadedBy(d.getUploadedBy())
                                        .uploaderName(
                                                ProjectTeamServiceImpl.nameOf(
                                                        users.get(d.getUploadedBy())))
                                        .uploadedAt(d.getUploadedAt())
                                        .build())
                .toList();
    }
}
