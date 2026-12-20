package com.housingplatform.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.AgentResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class RealEstateAgentMapperTest {

    private final RealEstateAgentMapper mapper = Mappers.getMapper(RealEstateAgentMapper.class);

    @Test
    void anAgentIsSentWithWhoTheyAreSoTheCompanysListCanNameThem() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFirstName("Meron");
        user.setLastName("Girma");
        user.setEmail("meron@example.et");
        user.setPhoneNumber("+251911000000");
        user.setPaymentPhone("+251922000000");
        RealEstateAgent agent = new RealEstateAgent();
        agent.setId(UUID.randomUUID());
        agent.setUser(user);

        AgentResponse sent = mapper.toResponse(agent);

        assertThat(sent.getUserId()).isEqualTo(user.getId());
        assertThat(sent.getUser().getFirstName()).isEqualTo("Meron");
        assertThat(sent.getUser().getLastName()).isEqualTo("Girma");
        assertThat(sent.getUser().getEmail()).isEqualTo("meron@example.et");
        assertThat(sent.getUser().getPhoneNumber()).isEqualTo("+251911000000");
        // The rest of the account is not the company's to read.
        assertThat(sent.getUser().getPaymentPhone()).isNull();
        assertThat(sent.getUser().getRoles()).isNull();
    }
}
