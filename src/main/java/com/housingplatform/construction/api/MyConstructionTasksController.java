package com.housingplatform.construction.api;

import com.housingplatform.construction.dto.ProjectTaskResponse;
import com.housingplatform.construction.service.ProjectTaskService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/construction-tasks")
@Tag(name = "Construction Project Tasks")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class MyConstructionTasksController {

    private final ProjectTaskService taskService;

    @GetMapping("/mine")
    @Operation(summary = "The caller's tasks in every project: unfinished first, by due date")
    public List<ProjectTaskResponse> mine() {
        return taskService.myTasks();
    }
}
