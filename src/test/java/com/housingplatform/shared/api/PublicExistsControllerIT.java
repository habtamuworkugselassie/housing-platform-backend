package com.housingplatform.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class PublicExistsControllerIT extends BaseIntegrationTest {

  @Autowired MockMvc mockMvc;
  @Autowired OrganizationRepository organizations;

  private int status(String uri) throws Exception {
    return mockMvc
        .perform(get("/api/v1/public/exists").header("X-Original-URI", uri))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  @Test
  void existingRecordsPassAndMissingOnesAreGone() throws Exception {
    Organization org =
        organizations.save(
            Organization.builder()
                .name("Exists Co " + System.nanoTime())
                .type(Organization.OrganizationType.SUPPLIER)
                .status(Organization.OrganizationStatus.APPROVED)
                .build());
    assertThat(status("/organizations/" + org.getId())).isEqualTo(204);
    assertThat(status("/am/organizations/" + org.getId() + "?utm=x")).isEqualTo(204);
    assertThat(status("/organizations/" + UUID.randomUUID())).isEqualTo(403);
    assertThat(status("/properties/" + UUID.randomUUID())).isEqualTo(403);
    assertThat(status("/buildings/" + UUID.randomUUID())).isEqualTo(403);
    // Anything that is not a detail URL is none of this check's business.
    assertThat(status("/properties")).isEqualTo(204);
    assertThat(status("/properties/not-a-uuid")).isEqualTo(204);
    assertThat(mockMvc.perform(get("/api/v1/public/exists")).andReturn().getResponse().getStatus())
        .isEqualTo(204);
  }
}
