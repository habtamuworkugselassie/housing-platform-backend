package com.housingplatform.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import com.housingplatform.shared.util.PlatformTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * A project's team and the tasks of its phases, over HTTP: the team is people of the project's own
 * company, a task goes only to a team member, completing it dates it, and another company sees
 * nothing.
 */
@AutoConfigureMockMvc
class ProjectTasksIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtTokenProvider jwt;
    @Autowired ConstructionProjectRepository projects;
    @Autowired ConstructionPhaseRepository phases;
    @Autowired UserRepository users;
    @Autowired OrganizationRepository organizations;

    @Test
    void theTeamIsTheCompanysPeopleAndTasksGoToItsMembers() throws Exception {
        Organization company = company();
        User owner = user("Owner", company);
        User colleague = user("Abebe", company);
        Organization otherCompany = company();
        User outsider = user("Outsider", otherCompany);
        ConstructionProject project =
                projects.save(
                        ConstructionProject.builder()
                                .name("Bole tower")
                                .realEstateCompanyId(company.getId())
                                .status(ConstructionProject.ProjectStatus.IN_PROGRESS)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .currency(com.housingplatform.shared.domain.Currency.ETB)
                                .build());
        ConstructionPhase phase =
                phases.save(
                        ConstructionPhase.builder()
                                .project(project)
                                .name("Foundation")
                                .status(ConstructionPhase.PhaseStatus.IN_PROGRESS)
                                .type(ConstructionPhase.PhaseType.values()[0])
                                .sequence(1)
                                .build());
        String base = "/api/v1/construction-projects/" + project.getId();
        String ownerToken = token(owner, company);

        // Candidates are the company's own people; someone of another company cannot join.
        JsonNode candidates = json(call(get(base + "/team/candidates"), ownerToken, 200));
        assertThat(candidates.findValuesAsText("name")).contains("Abebe Tesfaye");
        assertThat(candidates.findValuesAsText("name")).doesNotContain("Outsider Tesfaye");
        call(post(base + "/team"), ownerToken, Map.of("userId", outsider.getId()), 400);
        JsonNode member =
                json(
                        call(
                                post(base + "/team"),
                                ownerToken,
                                Map.of("userId", colleague.getId(), "role", "FOREMAN"),
                                201));
        assertThat(member.get("role").asText()).isEqualTo("FOREMAN");
        call(post(base + "/team"), ownerToken, Map.of("userId", colleague.getId()), 400);

        // A task goes only to a team member; one past its due date is overdue.
        call(
                post(base + "/tasks"),
                ownerToken,
                Map.of("phaseId", phase.getId(), "name", "Pour", "assignedTo", owner.getId()),
                400);
        String yesterday = PlatformTime.today().minusDays(1).toString();
        JsonNode task =
                json(
                        call(
                                post(base + "/tasks"),
                                ownerToken,
                                Map.of(
                                        "phaseId",
                                        phase.getId(),
                                        "name",
                                        "Pour the slab",
                                        "priority",
                                        "HIGH",
                                        "assignedTo",
                                        colleague.getId(),
                                        "dueDate",
                                        yesterday),
                                201));
        assertThat(task.get("status").asText()).isEqualTo("TODO");
        assertThat(task.get("assigneeName").asText()).isEqualTo("Abebe Tesfaye");
        assertThat(task.get("phaseName").asText()).isEqualTo("Foundation");
        assertThat(task.get("overdue").asBoolean()).isTrue();

        JsonNode done =
                json(
                        call(
                                put(base + "/tasks/" + task.get("id").asText() + "/status")
                                        .param("status", "COMPLETED"),
                                ownerToken,
                                200));
        assertThat(done.get("completionPercentage").asInt()).isEqualTo(100);
        assertThat(done.get("completedDate").asText()).isEqualTo(PlatformTime.today().toString());
        assertThat(done.get("overdue").asBoolean()).isFalse();

        // Another company sees neither the tasks nor the team.
        String outsiderToken = token(outsider, otherCompany);
        call(get(base + "/tasks"), outsiderToken, 404);
        call(get(base + "/team"), outsiderToken, 404);

        // Taking the colleague off the team unassigns their open work, not their finished work.
        JsonNode open =
                json(
                        call(
                                post(base + "/tasks"),
                                ownerToken,
                                Map.of(
                                        "phaseId", phase.getId(),
                                        "name", "Cure",
                                        "assignedTo", colleague.getId()),
                                201));
        call(delete(base + "/team/" + member.get("id").asText()), ownerToken, 204);
        JsonNode tasks = json(call(get(base + "/tasks"), ownerToken, 200));
        for (JsonNode t : tasks) {
            if (t.get("id").asText().equals(open.get("id").asText())) {
                assertThat(t.get("assignedTo").isNull()).isTrue();
            } else {
                assertThat(t.get("assignedTo").asText()).isEqualTo(colleague.getId().toString());
            }
        }
        assertThat(json(call(get(base + "/team"), ownerToken, 200))).isEmpty();
        // And they can be added back.
        call(post(base + "/team"), ownerToken, Map.of("userId", colleague.getId()), 201);

        JsonNode choices = json(call(get(base + "/choices"), ownerToken, 200));
        assertThat(choices.get("taskStatuses").toString()).contains("COMPLETED", "BLOCKED");
        assertThat(choices.get("teamRoles").toString()).contains("FOREMAN");
        assertThat(choices.get("issueTypes").toString()).contains("RISK");
        assertThat(choices.get("documentTypes").toString()).contains("PERMIT");
    }

    @Test
    void subTasksRollUpIntoThePhaseAndMyTasksListsMine() throws Exception {
        Organization company = company();
        User owner = user("Owner", company);
        User colleague = user("Abebe", company);
        ConstructionProject project = project(company);
        ConstructionPhase phase = phase(project, "Foundation");
        String base = "/api/v1/construction-projects/" + project.getId();
        String ownerToken = token(owner, company);
        call(post(base + "/team"), ownerToken, Map.of("userId", colleague.getId()), 201);

        JsonNode main =
                json(
                        call(
                                post(base + "/tasks"),
                                ownerToken,
                                Map.of("phaseId", phase.getId(), "name", "Slab"),
                                201));
        JsonNode sub =
                json(
                        call(
                                post(base + "/tasks"),
                                ownerToken,
                                Map.of(
                                        "phaseId", phase.getId(),
                                        "name", "Rebar",
                                        "parentTaskId", main.get("id").asText(),
                                        "assignedTo", colleague.getId()),
                                201));
        assertThat(sub.get("parentTaskName").asText()).isEqualTo("Slab");
        // One level only: a sub-task has no sub-tasks, and a task is not part of itself.
        call(
                post(base + "/tasks"),
                ownerToken,
                Map.of(
                        "phaseId",
                        phase.getId(),
                        "name",
                        "Tie wire",
                        "parentTaskId",
                        sub.get("id").asText()),
                400);
        call(
                put(base + "/tasks/" + main.get("id").asText()),
                ownerToken,
                Map.of(
                        "phaseId",
                        phase.getId(),
                        "name",
                        "Slab",
                        "parentTaskId",
                        main.get("id").asText()),
                400);

        // The phase is as far as its tasks: one of two done is 50%, and it is under way.
        call(
                put(base + "/tasks/" + sub.get("id").asText() + "/status")
                        .param("status", "COMPLETED"),
                ownerToken,
                200);
        ConstructionPhase rolled = phases.findById(phase.getId()).orElseThrow();
        assertThat(rolled.getCompletionPercentage()).isEqualTo(50);
        assertThat(rolled.getStatus()).isEqualTo(ConstructionPhase.PhaseStatus.IN_PROGRESS);
        call(
                put(base + "/tasks/" + main.get("id").asText() + "/status")
                        .param("status", "COMPLETED"),
                ownerToken,
                200);
        assertThat(phases.findById(phase.getId()).orElseThrow().getStatus())
                .isEqualTo(ConstructionPhase.PhaseStatus.COMPLETED);

        // Reopening a task takes away its 100%, so the phase is under way again, not completed.
        String mainStatus = base + "/tasks/" + main.get("id").asText() + "/status";
        JsonNode reopened =
                json(call(put(mainStatus).param("status", "IN_PROGRESS"), ownerToken, 200));
        assertThat(reopened.get("completionPercentage").asInt()).isZero();
        assertThat(reopened.get("completedDate").isNull()).isTrue();
        ConstructionPhase again = phases.findById(phase.getId()).orElseThrow();
        assertThat(again.getStatus()).isEqualTo(ConstructionPhase.PhaseStatus.IN_PROGRESS);
        assertThat(again.getCompletionPercentage()).isEqualTo(50);
        // An unfinished task typed as 100% still does not complete the phase.
        call(
                put(base + "/tasks/" + main.get("id").asText()),
                ownerToken,
                Map.of("phaseId", phase.getId(), "name", "Slab", "completionPercentage", 100),
                200);
        assertThat(phases.findById(phase.getId()).orElseThrow().getStatus())
                .isEqualTo(ConstructionPhase.PhaseStatus.IN_PROGRESS);
        call(put(mainStatus).param("status", "COMPLETED"), ownerToken, 200);

        // The colleague's own list holds the task given to them, with its project.
        JsonNode mine =
                json(call(get("/api/v1/construction-tasks/mine"), token(colleague, company), 200));
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("name").asText()).isEqualTo("Rebar");
        assertThat(mine.get(0).get("projectName").asText()).isEqualTo("Bole tower");

        // Deleting the main task takes its sub-task with it.
        call(delete(base + "/tasks/" + main.get("id").asText()), ownerToken, 204);
        assertThat(json(call(get(base + "/tasks"), ownerToken, 200))).isEmpty();
    }

    @Test
    void milestonesIssuesAndDocumentsOfAProject() throws Exception {
        Organization company = company();
        User owner = user("Owner", company);
        User colleague = user("Abebe", company);
        ConstructionProject project = project(company);
        ConstructionPhase phase = phase(project, "Foundation");
        String base = "/api/v1/construction-projects/" + project.getId();
        String ownerToken = token(owner, company);
        call(post(base + "/team"), ownerToken, Map.of("userId", colleague.getId()), 201);
        String yesterday = PlatformTime.today().minusDays(1).toString();

        // A milestone past its date is overdue until achieved; achieving it dates it.
        JsonNode m =
                json(
                        call(
                                post(base + "/milestones"),
                                ownerToken,
                                Map.of(
                                        "name",
                                        "Foundation done",
                                        "targetDate",
                                        yesterday,
                                        "critical",
                                        true,
                                        "phaseId",
                                        phase.getId()),
                                201));
        assertThat(m.get("overdue").asBoolean()).isTrue();
        assertThat(m.get("critical").asBoolean()).isTrue();
        JsonNode achieved =
                json(
                        call(
                                put(base + "/milestones/" + m.get("id").asText()),
                                ownerToken,
                                Map.of(
                                        "name",
                                        "Foundation done",
                                        "targetDate",
                                        yesterday,
                                        "status",
                                        "ACHIEVED"),
                                200));
        assertThat(achieved.get("overdue").asBoolean()).isFalse();
        assertThat(achieved.get("actualDate").asText()).isEqualTo(PlatformTime.today().toString());
        call(post(base + "/milestones"), ownerToken, Map.of("name", "No date"), 400);

        // An issue is reported by the caller, given to a team member, and dated when resolved.
        JsonNode issue =
                json(
                        call(
                                post(base + "/issues"),
                                ownerToken,
                                Map.of(
                                        "title", "Cement delivery late",
                                        "description", "The supplier moved the date",
                                        "type", "RISK",
                                        "severity", "HIGH",
                                        "assignedTo", colleague.getId(),
                                        "dueDate", yesterday),
                                201));
        assertThat(issue.get("reporterName").asText()).isEqualTo("Owner Tesfaye");
        assertThat(issue.get("assigneeName").asText()).isEqualTo("Abebe Tesfaye");
        assertThat(issue.get("overdue").asBoolean()).isTrue();
        JsonNode resolved =
                json(
                        call(
                                put(base + "/issues/" + issue.get("id").asText()),
                                ownerToken,
                                Map.of(
                                        "title", "Cement delivery late",
                                        "description", "The supplier moved the date",
                                        "status", "RESOLVED",
                                        "resolution", "Another supplier"),
                                200));
        assertThat(resolved.get("resolvedDate").asText())
                .isEqualTo(PlatformTime.today().toString());
        assertThat(resolved.get("overdue").asBoolean()).isFalse();
        call(
                post(base + "/issues"),
                ownerToken,
                Map.of(
                        "title",
                        "Outsider",
                        "description",
                        "x",
                        "assignedTo",
                        user("Outside", company()).getId()),
                400);

        // A document is private: stored, read back through the project, and a second upload with
        // the same name is its next version.
        String first = upload(base, ownerToken, "permit.pdf", "Building permit", "PERMIT");
        String second = upload(base, ownerToken, "permit-v2.pdf", "Building permit", "PERMIT");
        JsonNode docs = json(call(get(base + "/documents"), ownerToken, 200));
        assertThat(docs).hasSize(2);
        assertThat(docs.get(0).get("id").asText()).isEqualTo(second);
        assertThat(docs.get(0).get("versionNumber").asInt()).isEqualTo(2);
        assertThat(docs.get(0).get("latest").asBoolean()).isTrue();
        assertThat(docs.get(1).get("latest").asBoolean()).isFalse();
        MockHttpServletResponse file =
                call(get(base + "/documents/" + second + "/file"), ownerToken, 200);
        assertThat(file.getContentAsByteArray()).containsExactly(1, 2, 3);
        assertThat(file.getContentType()).isEqualTo("application/pdf");
        Organization other = company();
        call(
                get(base + "/documents/" + second + "/file"),
                token(user("Outsider", other), other),
                404);
        // Deleting the latest makes the one before it the latest again.
        call(delete(base + "/documents/" + second), ownerToken, 204);
        JsonNode left = json(call(get(base + "/documents"), ownerToken, 200));
        assertThat(left).hasSize(1);
        assertThat(left.get(0).get("latest").asBoolean()).isTrue();
        call(delete(base + "/documents/" + first), ownerToken, 204);
        // A program is not a document.
        MockHttpServletResponse refused =
                mockMvc.perform(
                                multipart(base + "/documents")
                                        .file(
                                                new MockMultipartFile(
                                                        "file",
                                                        "run.exe",
                                                        "application/x-msdownload",
                                                        new byte[] {1}))
                                        .header("Authorization", "Bearer " + ownerToken))
                        .andReturn()
                        .getResponse();
        assertThat(refused.getStatus()).isEqualTo(400);
    }

    @Test
    void siteLogChangeOrdersAndTheBudgetTheyRevise() throws Exception {
        Organization company = company();
        User owner = user("Owner", company);
        User colleague = user("Abebe", company);
        ConstructionProject project = project(company);
        project.setBudget(new java.math.BigDecimal("1000000"));
        project.setPlannedEndDate(java.time.LocalDate.of(2027, 6, 30));
        projects.save(project);
        ConstructionPhase phase = phase(project, "Foundation");
        phase.setBudget(new java.math.BigDecimal("400000"));
        phase.setActualCost(new java.math.BigDecimal("450000"));
        phases.save(phase);
        String base = "/api/v1/construction-projects/" + project.getId();
        String ownerToken = token(owner, company);
        String colleagueToken = token(colleague, company);
        String today = PlatformTime.today().toString();

        // One site log a day, never for a day still to come.
        JsonNode log =
                json(
                        call(
                                post(base + "/daily-logs"),
                                ownerToken,
                                Map.of(
                                        "logDate",
                                        today,
                                        "weather",
                                        "RAINY",
                                        "workersOnSite",
                                        18,
                                        "workDone",
                                        "Poured the slab"),
                                201));
        assertThat(log.get("authorName").asText()).isEqualTo("Owner Tesfaye");
        call(
                post(base + "/daily-logs"),
                colleagueToken,
                Map.of("logDate", today, "workDone", "Again"),
                400);
        call(
                post(base + "/daily-logs"),
                ownerToken,
                Map.of(
                        "logDate",
                        PlatformTime.today().plusDays(1).toString(),
                        "workDone",
                        "Tomorrow"),
                400);
        assertThat(json(call(get(base + "/daily-logs"), colleagueToken, 200))).hasSize(1);

        // A change order is numbered, and approved by someone other than who asked.
        JsonNode co =
                json(
                        call(
                                post(base + "/change-orders"),
                                ownerToken,
                                Map.of(
                                        "title",
                                        "Extra basement floor",
                                        "description",
                                        "The client wants parking",
                                        "reason",
                                        "CLIENT_REQUEST",
                                        "costImpact",
                                        250000,
                                        "timeImpactDays",
                                        30,
                                        "phaseId",
                                        phase.getId()),
                                201));
        assertThat(co.get("number").asInt()).isEqualTo(1);
        assertThat(co.get("status").asText()).isEqualTo("PROPOSED");
        assertThat(co.get("canDecide").asBoolean()).isFalse();
        String decide = base + "/change-orders/" + co.get("id").asText() + "/decision";
        call(post(decide), ownerToken, Map.of("approve", true), 400);
        JsonNode pending = json(call(get(base + "/budget"), ownerToken, 200));
        assertThat(pending.get("pendingChanges").decimalValue()).isEqualByComparingTo("250000");
        assertThat(pending.get("revisedBudget").decimalValue()).isEqualByComparingTo("1000000");
        JsonNode approved =
                json(
                        call(
                                post(decide),
                                colleagueToken,
                                Map.of("approve", true, "note", "Agreed with the client"),
                                200));
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.get("deciderName").asText()).isEqualTo("Abebe Tesfaye");
        // Decided is final: no second decision, no edit, no cancel.
        call(post(decide), colleagueToken, Map.of("approve", false), 400);
        call(post(base + "/change-orders/" + co.get("id").asText() + "/cancel"), ownerToken, 400);
        JsonNode second =
                json(
                        call(
                                post(base + "/change-orders"),
                                colleagueToken,
                                Map.of(
                                        "title",
                                        "Cheaper tiles",
                                        "description",
                                        "Local tiles",
                                        "costImpact",
                                        -20000),
                                201));
        assertThat(second.get("number").asInt()).isEqualTo(2);
        call(
                post(base + "/change-orders/" + second.get("id").asText() + "/cancel"),
                colleagueToken,
                200);

        // The budget is revised by the approved change; the cancelled one counts for nothing.
        JsonNode budget = json(call(get(base + "/budget"), ownerToken, 200));
        assertThat(budget.get("originalBudget").decimalValue()).isEqualByComparingTo("1000000");
        assertThat(budget.get("approvedChanges").decimalValue()).isEqualByComparingTo("250000");
        assertThat(budget.get("revisedBudget").decimalValue()).isEqualByComparingTo("1250000");
        assertThat(budget.get("spent").decimalValue()).isEqualByComparingTo("450000");
        assertThat(budget.get("remaining").decimalValue()).isEqualByComparingTo("800000");
        assertThat(budget.get("overBudget").asBoolean()).isFalse();
        assertThat(budget.get("pendingChanges").decimalValue()).isEqualByComparingTo("0");
        assertThat(budget.get("revisedEndDate").asText()).isEqualTo("2027-07-30");
        JsonNode phaseRow = budget.get("phases").get(0);
        // 400 000 planned + 250 000 approved for it, 450 000 spent: within its revised budget.
        assertThat(phaseRow.get("revisedBudget").decimalValue()).isEqualByComparingTo("650000");
        assertThat(phaseRow.get("variance").decimalValue()).isEqualByComparingTo("200000");
        assertThat(phaseRow.get("overBudget").asBoolean()).isFalse();

        Organization other = company();
        call(get(base + "/budget"), token(user("Outsider", other), other), 404);
        call(get(base + "/daily-logs"), token(user("Outsider2", other), other), 404);
    }

    private String upload(String base, String token, String fileName, String name, String type)
            throws Exception {
        MockHttpServletResponse r =
                mockMvc.perform(
                                multipart(base + "/documents")
                                        .file(
                                                new MockMultipartFile(
                                                        "file",
                                                        fileName,
                                                        "application/pdf",
                                                        new byte[] {1, 2, 3}))
                                        .param("name", name)
                                        .param("documentType", type)
                                        .header("Authorization", "Bearer " + token))
                        .andReturn()
                        .getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
        return json(r).get("id").asText();
    }

    private ConstructionProject project(Organization company) {
        return projects.save(
                ConstructionProject.builder()
                        .name("Bole tower")
                        .realEstateCompanyId(company.getId())
                        .status(ConstructionProject.ProjectStatus.IN_PROGRESS)
                        .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                        .currency(com.housingplatform.shared.domain.Currency.ETB)
                        .build());
    }

    private ConstructionPhase phase(ConstructionProject project, String name) {
        return phases.save(
                ConstructionPhase.builder()
                        .project(project)
                        .name(name)
                        .status(ConstructionPhase.PhaseStatus.NOT_STARTED)
                        .type(ConstructionPhase.PhaseType.FOUNDATION)
                        .completionPercentage(0)
                        .sequence(1)
                        .build());
    }

    private Organization company() {
        return organizations.saveAndFlush(
                Organization.builder()
                        .name("Builder " + System.nanoTime())
                        .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private User user(String firstName, Organization org) {
        return users.saveAndFlush(
                User.builder()
                        .email("team-" + UUID.randomUUID() + "@example.com")
                        .passwordHash("x")
                        .passwordSet(false)
                        .firstName(firstName)
                        .lastName("Tesfaye")
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .organization(org)
                        .roles(new HashSet<>(Set.of(User.UserRole.REALTOR)))
                        .build());
    }

    private String token(User u, Organization org) {
        return jwt.generateToken(
                u.getId(),
                u.getEmail(),
                List.of(PortalScope.REALTOR),
                List.of("USER"),
                org.getId());
    }

    private MockHttpServletResponse call(
            MockHttpServletRequestBuilder req, String token, int status) throws Exception {
        return call(req, token, null, status);
    }

    private MockHttpServletResponse call(
            MockHttpServletRequestBuilder req, String token, Object body, int status)
            throws Exception {
        req.header("Authorization", "Bearer " + token);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        MockHttpServletResponse r = mockMvc.perform(req).andReturn().getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(status);
        return r;
    }

    private JsonNode json(MockHttpServletResponse r) throws Exception {
        return objectMapper.readTree(r.getContentAsString());
    }
}
