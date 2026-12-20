package com.housingplatform.identity.service;

import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.AgentResponse;
import com.housingplatform.identity.dto.UserResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.NullValuePropertyMappingStrategy;

@Mapper(
        componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface RealEstateAgentMapper {
    @Mapping(source = "user.id", target = "userId")
    @Mapping(source = "organization.id", target = "organizationId")
    @Mapping(source = "user", target = "user", qualifiedByName = "agentPerson")
    @Mapping(target = "organization", ignore = true)
    AgentResponse toResponse(RealEstateAgent agent);

    /**
     * Who the agent is, for the company's own list of agents: name, email, phone, photo and status.
     * The rest of the account (roles, payment details) is not the company's to read. It was left
     * out altogether before, so the list showed an agent with no name.
     */
    @Named("agentPerson")
    default UserResponse agentPerson(User user) {
        if (user == null) return null;
        UserResponse person = new UserResponse();
        person.setId(user.getId());
        person.setEmail(user.getEmail());
        person.setFirstName(user.getFirstName());
        person.setLastName(user.getLastName());
        person.setPhoneNumber(user.getPhoneNumber());
        person.setStatus(user.getStatus());
        return person;
    }
}
