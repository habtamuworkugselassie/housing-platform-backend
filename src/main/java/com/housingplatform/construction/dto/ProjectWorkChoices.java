package com.housingplatform.construction.dto;

import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.domain.BoqRateComponent;
import com.housingplatform.construction.domain.ConstructionChangeOrder;
import com.housingplatform.construction.domain.ConstructionDailyLog;
import com.housingplatform.construction.domain.ProjectDocument;
import com.housingplatform.construction.domain.ProjectIssue;
import com.housingplatform.construction.domain.ProjectMilestone;
import com.housingplatform.construction.domain.ProjectTask;
import com.housingplatform.construction.domain.ProjectTeamMember;
import java.util.Arrays;
import java.util.List;

/**
 * The values the fields of a project's tasks, team, milestones, issues and documents take, read
 * from the entities' enums so that no screen lists them.
 */
public record ProjectWorkChoices(
        List<String> taskStatuses,
        List<String> priorities,
        List<String> teamRoles,
        List<String> milestoneStatuses,
        List<String> issueTypes,
        List<String> issueSeverities,
        List<String> issueStatuses,
        List<String> documentTypes,
        List<String> weatherConditions,
        List<String> changeOrderStatuses,
        List<String> changeOrderReasons,
        List<String> boqItemKinds,
        List<String> boqCostKinds) {

    public static ProjectWorkChoices current() {
        return new ProjectWorkChoices(
                names(ProjectTask.TaskStatus.values()),
                names(ProjectTask.TaskPriority.values()),
                names(ProjectTeamMember.TeamRole.values()),
                names(ProjectMilestone.MilestoneStatus.values()),
                names(ProjectIssue.IssueType.values()),
                names(ProjectIssue.IssueSeverity.values()),
                names(ProjectIssue.IssueStatus.values()),
                names(ProjectDocument.DocumentType.values()),
                names(ConstructionDailyLog.Weather.values()),
                names(ConstructionChangeOrder.Status.values()),
                names(ConstructionChangeOrder.Reason.values()),
                names(BoQItem.Kind.values()),
                names(BoqRateComponent.Kind.values()));
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }
}
