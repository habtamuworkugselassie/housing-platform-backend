package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Submitting a property: the price is optional (no price is "Price on request", stored as ETB 1),
 * and a shop has no bedrooms or bathrooms. Production inserted a property without a price and
 * failed on the legacy price column and the price check; run this against a Postgres built from the
 * migrations as well as on H2.
 */
@AutoConfigureMockMvc
class PropertyCreateRulesIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired RealEstateAgentRepository agents;

    @Test
    void aShopWithoutAPriceIsSavedAsPriceOnRequestWithNoRooms() throws Exception {
        Organization company =
                organizations.save(
                        Organization.builder()
                                .name("Shops Co " + System.nanoTime())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        User user =
                users.save(
                        User.builder()
                                .email("shop-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Shop")
                                .lastName("Agent")
                                .status(User.UserStatus.ACTIVE)
                                .organization(company)
                                .build());
        agents.save(
                RealEstateAgent.builder()
                        .user(user)
                        .organization(company)
                        .status(RealEstateAgent.AgentStatus.ACTIVE)
                        .isSuperAgent(true)
                        .build());
        String token =
                jwtTokenProvider.generateToken(
                        user.getId(),
                        user.getEmail(),
                        List.of(PortalScope.REALTOR),
                        List.of("USER"));
        String body =
                "{\"title\":\"Ground Floor Shop #1\",\"type\":\"SHOP\",\"category\":\"FOR_SALE\","
                        + "\"constructionStatus\":\"UNDER_CONSTRUCTION\",\"address\":\"Piassa\","
                        + "\"city\":\"Addis Ababa\",\"country\":\"Ethiopia\",\"area\":12,"
                        + "\"floorNumber\":0,\"bedrooms\":2,\"bathrooms\":1,\"isFullyFurnished\":true,"
                        + "\"realEstateCompanyId\":\""
                        + company.getId()
                        + "\"}";

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/properties")
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andReturn();

        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString())
                .isEqualTo(201);
        JsonNode p = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(p.path("type").asText()).isEqualTo("SHOP");
        assertThat(p.path("priceETB").decimalValue()).isEqualByComparingTo("1");
        assertThat(p.path("bedrooms").isNull() || p.path("bedrooms").isMissingNode()).isTrue();
        assertThat(p.path("bathrooms").isNull() || p.path("bathrooms").isMissingNode()).isTrue();
        assertThat(p.path("area").asDouble()).isEqualTo(12.0);
    }
}
