package com.housingplatform.construction.api;

import com.housingplatform.construction.domain.ProjectDocument;
import com.housingplatform.construction.dto.ProjectDocumentResponse;
import com.housingplatform.construction.dto.ProjectIssueRequest;
import com.housingplatform.construction.dto.ProjectIssueResponse;
import com.housingplatform.construction.dto.ProjectMilestoneRequest;
import com.housingplatform.construction.dto.ProjectMilestoneResponse;
import com.housingplatform.construction.dto.ProjectWorkChoices;
import com.housingplatform.construction.service.ProjectDocumentService;
import com.housingplatform.construction.service.ProjectIssueService;
import com.housingplatform.construction.service.ProjectMilestoneService;
import com.housingplatform.property.api.DocumentFileResponses;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** A construction project's milestones, issues and documents, and the choices their forms offer. */
@RestController
@RequestMapping("/api/v1/construction-projects/{projectId}")
@Tag(
        name = "Construction Project Work",
        description = "Milestones, issues and documents of a project")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class ProjectWorkController {

    private final ProjectMilestoneService milestones;
    private final ProjectIssueService issues;
    private final ProjectDocumentService documents;

    @GetMapping("/choices")
    @Operation(
            summary = "The values the forms of tasks, team, milestones, issues and documents offer")
    public ProjectWorkChoices choices(@PathVariable UUID projectId) {
        return ProjectWorkChoices.current();
    }

    // ---------------------------------------------------------------- milestones

    @GetMapping("/milestones")
    @Operation(summary = "The project's milestones, by target date")
    public List<ProjectMilestoneResponse> getMilestones(@PathVariable UUID projectId) {
        return milestones.getMilestones(projectId);
    }

    @PostMapping("/milestones")
    public ResponseEntity<ProjectMilestoneResponse> createMilestone(
            @PathVariable UUID projectId, @Valid @RequestBody ProjectMilestoneRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(milestones.create(projectId, request));
    }

    @PutMapping("/milestones/{milestoneId}")
    public ProjectMilestoneResponse updateMilestone(
            @PathVariable UUID projectId,
            @PathVariable UUID milestoneId,
            @Valid @RequestBody ProjectMilestoneRequest request) {
        return milestones.update(projectId, milestoneId, request);
    }

    @DeleteMapping("/milestones/{milestoneId}")
    public ResponseEntity<Void> deleteMilestone(
            @PathVariable UUID projectId, @PathVariable UUID milestoneId) {
        milestones.delete(projectId, milestoneId);
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- issues and risks

    @GetMapping("/issues")
    @Operation(summary = "The project's issues, risks, blockers and change requests, newest first")
    public List<ProjectIssueResponse> getIssues(@PathVariable UUID projectId) {
        return issues.getIssues(projectId);
    }

    @PostMapping("/issues")
    public ResponseEntity<ProjectIssueResponse> createIssue(
            @PathVariable UUID projectId, @Valid @RequestBody ProjectIssueRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(issues.create(projectId, request));
    }

    @PutMapping("/issues/{issueId}")
    public ProjectIssueResponse updateIssue(
            @PathVariable UUID projectId,
            @PathVariable UUID issueId,
            @Valid @RequestBody ProjectIssueRequest request) {
        return issues.update(projectId, issueId, request);
    }

    @DeleteMapping("/issues/{issueId}")
    public ResponseEntity<Void> deleteIssue(
            @PathVariable UUID projectId, @PathVariable UUID issueId) {
        issues.delete(projectId, issueId);
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- documents

    @GetMapping("/documents")
    @Operation(summary = "The project's documents, every version")
    public List<ProjectDocumentResponse> getDocuments(@PathVariable UUID projectId) {
        return documents.getDocuments(projectId);
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a document; one with an earlier one's name is its next version")
    public ResponseEntity<ProjectDocumentResponse> uploadDocument(
            @PathVariable UUID projectId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "documentType", required = false)
                    ProjectDocument.DocumentType documentType,
            @RequestParam(value = "phaseId", required = false) UUID phaseId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(documents.upload(projectId, file, name, description, documentType, phaseId));
    }

    @GetMapping("/documents/{documentId}/file")
    @Operation(summary = "Open a document's file")
    public ResponseEntity<Resource> documentFile(
            @PathVariable UUID projectId, @PathVariable UUID documentId) throws IOException {
        return DocumentFileResponses.inline(documents.file(projectId, documentId));
    }

    @DeleteMapping("/documents/{documentId}")
    public ResponseEntity<Void> deleteDocument(
            @PathVariable UUID projectId, @PathVariable UUID documentId) {
        documents.delete(projectId, documentId);
        return ResponseEntity.noContent().build();
    }
}
