package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A property with no managing agent (seeded and imported ones) could not be edited: the agent check
 * called equals on a null agent id and every save failed with a server error. An agent of the
 * owning company may now edit it; an agent of another company still may not.
 */
@AutoConfigureMockMvc
class PropertyWithoutAgentEditIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired RealEstateAgentRepository agents;
    @Autowired PropertyRepository properties;

    @Test
    void theOwningCompanysAgentEditsAPropertyThatHasNoAgent() throws Exception {
        Organization company = company("Seeded Co");
        Organization other = company("Other Co");
        RealEstateAgent agent = agent(company);
        RealEstateAgent outsider = agent(other);
        Property property =
                properties.save(
                        Property.builder()
                                .title("Seeded apartment")
                                .address("Piassa")
                                .city("Addis Ababa")
                                .country("Ethiopia")
                                .type(Property.PropertyType.APARTMENT)
                                .status(Property.PropertyStatus.AVAILABLE)
                                .verificationStatus(Property.VerificationStatus.VERIFIED)
                                .constructionStatus(Property.ConstructionStatus.READY_TO_MOVE)
                                .category(Property.PropertyCategory.FOR_SALE)
                                .priceETB(BigDecimal.ONE)
                                .realEstateCompanyId(company.getId())
                                .build());
        String body =
                "{\"title\":\"Seeded apartment, renamed\",\"type\":\"APARTMENT\",\"address\":\"Piassa\","
                        + "\"city\":\"Addis Ababa\",\"country\":\"Ethiopia\",\"priceETB\":1}";
        String path = "/api/v1/properties/" + property.getId();

        assertThat(status(path, body, agent)).isEqualTo(200);
        assertThat(properties.findById(property.getId()).orElseThrow().getTitle())
                .isEqualTo("Seeded apartment, renamed");
        // Another company's agent is refused, not answered with a server error.
        assertThat(status(path, body, outsider)).isBetween(400, 403);
    }

    private int status(String path, String body, RealEstateAgent agent) throws Exception {
        String token =
                jwtTokenProvider.generateToken(
                        agent.getUser().getId(),
                        "edit-test@example.com",
                        List.of(PortalScope.REALTOR),
                        List.of("USER"));
        return mockMvc.perform(
                        put(path)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private Organization company(String name) {
        return organizations.save(
                Organization.builder()
                        .name(name + " " + System.nanoTime())
                        .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private RealEstateAgent agent(Organization org) {
        User user =
                users.save(
                        User.builder()
                                .email("edit-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Edit")
                                .lastName("Agent")
                                .status(User.UserStatus.ACTIVE)
                                .organization(org)
                                .build());
        // Not a super agent: before the fix the null agent id failed before that check mattered.
        return agents.save(
                RealEstateAgent.builder()
                        .user(user)
                        .organization(org)
                        .status(RealEstateAgent.AgentStatus.ACTIVE)
                        .isSuperAgent(false)
                        .build());
    }
}
