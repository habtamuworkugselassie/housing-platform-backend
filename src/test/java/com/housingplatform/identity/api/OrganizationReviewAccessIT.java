package com.housingplatform.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A company's reviews are public, like a property's: a visitor or a buyer reading the company page
 * must not get 401. Writing one needs a signed-in account.
 */
@AutoConfigureMockMvc
class OrganizationReviewAccessIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired OrganizationRepository organizations;

    @Test
    void anyoneCanReadACompanysReviewsButOnlyASignedInAccountCanWriteOne() throws Exception {
        Organization org =
                organizations.save(
                        Organization.builder()
                                .name("Review Co " + System.nanoTime())
                                .type(Organization.OrganizationType.CONTRACTOR)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        String path = "/api/v1/organizations/" + org.getId() + "/reviews";

        assertThat(mockMvc.perform(get(path)).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(
                        mockMvc.perform(
                                        post(path)
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content("{\"rating\":5,\"comment\":\"Good\"}"))
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(401);
    }
}
