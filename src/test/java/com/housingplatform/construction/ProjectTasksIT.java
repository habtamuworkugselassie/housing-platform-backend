package com.housingplatform.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

        JsonNode choices = json(call(get(base + "/tasks/choices"), ownerToken, 200));
        assertThat(choices.get("statuses").toString()).contains("COMPLETED", "BLOCKED");
        assertThat(choices.get("teamRoles").toString()).contains("FOREMAN");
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
