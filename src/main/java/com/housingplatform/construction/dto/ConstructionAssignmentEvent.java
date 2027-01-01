package com.housingplatform.construction.dto;

import java.util.UUID;

/**
 * Someone was given a task or an issue of a construction project. The notification module writes
 * them a notification after the commit; nobody is told about what they gave themselves.
 *
 * @param userId who was given it
 * @param actorUserId who gave it
 * @param projectId the project, for the notification's link
 * @param projectName the project's name, for the message
 * @param targetType "ProjectTask" or "ProjectIssue"
 * @param targetId the task or issue
 * @param title the task's name or the issue's title
 */
public record ConstructionAssignmentEvent(
        UUID userId,
        UUID actorUserId,
        UUID projectId,
        String projectName,
        String targetType,
        UUID targetId,
        String title) {}
