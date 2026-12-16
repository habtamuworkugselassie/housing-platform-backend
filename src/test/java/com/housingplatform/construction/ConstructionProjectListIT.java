package com.housingplatform.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The construction project list. A platform admin or super admin belongs to no company: they see
 * every company's projects (the admin portal's Construction page was empty for them, the request
 * failing with "User must be associated with an organization"). A company sees only its own.
 */
@AutoConfigureMockMvc
class ConstructionProjectListIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtTokenProvider jwt;
    @Autowired ConstructionProjectRepository projects;

    @Test
    void adminsSeeEveryCompanysProjectsAndACompanyOnlyItsOwn() throws Exception {
        UUID companyA = UUID.randomUUID();
        UUID companyB = UUID.randomUUID();
        project("Bole tower", companyA, ConstructionProject.ProjectStatus.IN_PROGRESS);
        project("Piassa shops", companyB, ConstructionProject.ProjectStatus.PLANNING);

        for (String scope : List.of(PortalScope.ADMIN, PortalScope.SUPER_ADMIN)) {
            String token =
                    jwt.generateToken(
                            UUID.randomUUID(),
                            "admin@example.com",
                            List.of(scope),
                            List.of("ADMIN"));
            assertThat(names(list("/api/v1/construction-projects?size=50", token)))
                    .as(scope)
                    .contains("Bole tower", "Piassa shops");
            assertThat(names(list("/api/v1/construction-projects?status=PLANNING&size=50", token)))
                    .as(scope)
                    .contains("Piassa shops")
                    .doesNotContain("Bole tower");
        }

        String company =
                jwt.generateToken(
                        UUID.randomUUID(),
                        "company@example.com",
                        List.of(PortalScope.REALTOR),
                        List.of("USER"),
                        companyA);
        assertThat(names(list("/api/v1/construction-projects?size=50", company)))
                .contains("Bole tower")
                .doesNotContain("Piassa shops");
    }

    @Test
    void anAdminEditsChangesTheStatusOfAndDeletesAnyCompanysProject() throws Exception {
        UUID company = UUID.randomUUID();
        ConstructionProject p =
                project("Kazanchis block", company, ConstructionProject.ProjectStatus.PLANNING);
        String admin =
                jwt.generateToken(
                        UUID.randomUUID(),
                        "admin@example.com",
                        List.of(PortalScope.ADMIN),
                        List.of("ADMIN"));
        String body =
                "{\"name\":\"Kazanchis block B\",\"realEstateCompanyId\":\""
                        + company
                        + "\",\"type\":\"RENOVATION\",\"currency\":\"ETB\",\"budget\":2500000}";
        MockHttpServletResponse edited =
                mockMvc.perform(
                                put("/api/v1/construction-projects/" + p.getId())
                                        .header("Authorization", "Bearer " + admin)
                                        .contentType(
                                                org.springframework.http.MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andReturn()
                        .getResponse();
        assertThat(edited.getStatus()).as(edited.getContentAsString()).isEqualTo(200);
        assertThat(projects.findById(p.getId()).orElseThrow().getName())
                .isEqualTo("Kazanchis block B");

        MockHttpServletResponse status =
                mockMvc.perform(
                                put("/api/v1/construction-projects/"
                                                + p.getId()
                                                + "/status?status=ON_HOLD")
                                        .header("Authorization", "Bearer " + admin))
                        .andReturn()
                        .getResponse();
        assertThat(status.getStatus()).as(status.getContentAsString()).isEqualTo(200);
        assertThat(projects.findById(p.getId()).orElseThrow().getStatus())
                .isEqualTo(ConstructionProject.ProjectStatus.ON_HOLD);

        MockHttpServletResponse deleted =
                mockMvc.perform(
                                delete("/api/v1/construction-projects/" + p.getId())
                                        .header("Authorization", "Bearer " + admin))
                        .andReturn()
                        .getResponse();
        assertThat(deleted.getStatus()).as(deleted.getContentAsString()).isEqualTo(204);
        assertThat(projects.existsById(p.getId())).isFalse();
    }

    private ConstructionProject project(
            String name, UUID company, ConstructionProject.ProjectStatus status) {
        return projects.save(
                ConstructionProject.builder()
                        .name(name)
                        .realEstateCompanyId(company)
                        .status(status)
                        .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                        .currency(com.housingplatform.shared.domain.Currency.ETB)
                        .build());
    }

    private MockHttpServletResponse list(String url, String token) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse();
    }

    private List<String> names(MockHttpServletResponse r) throws Exception {
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        JsonNode page = objectMapper.readTree(r.getContentAsString());
        List<String> out = new ArrayList<>();
        page.get("content").forEach(p -> out.add(p.get("name").asText()));
        return out;
    }
}
