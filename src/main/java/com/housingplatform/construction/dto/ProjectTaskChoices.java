package com.housingplatform.construction.dto;

import java.util.List;

/** The values a task's and a team member's fields take, read from the entities' enums. */
public record ProjectTaskChoices(
        List<String> statuses, List<String> priorities, List<String> teamRoles) {}
