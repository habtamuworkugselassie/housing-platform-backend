package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.ProjectDocument;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

/** A project document's details; its file is read from `/documents/{id}/file`. */
@Data
@Builder
public class ProjectDocumentResponse {
    private UUID id;
    private UUID projectId;
    private UUID phaseId;
    private String phaseName;
    private String name;
    private String description;
    private ProjectDocument.DocumentType documentType;
    private String fileName;
    private String contentType;
    private Long fileSize;
    private Integer versionNumber;
    private boolean latest;
    private UUID uploadedBy;
    private String uploaderName;
    private LocalDateTime uploadedAt;
}
