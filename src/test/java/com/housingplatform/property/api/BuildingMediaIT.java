package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.media.repository.MediaAttachmentRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * A building has pictures and videos of its own: the owning company adds and removes them, anyone
 * sees them on the building, and they are stored in the uploads directory like other uploads.
 */
@AutoConfigureMockMvc
class BuildingMediaIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired BuildingRepository buildings;
    @Autowired MediaAttachmentRepository media;
    @Autowired MediaStorageService storage;

    private final List<String> stored = new ArrayList<>();

    @AfterEach
    void removeStoredFiles() {
        stored.stream().filter(this::onDisk).forEach(storage::deleteByUrl);
    }

    @Test
    void theCompanyAddsAndRemovesPicturesAndAnyoneSeesThem() throws Exception {
        Organization company = company("Media Co");
        User owner = user(company);
        User outsider = user(company("Stranger Co"));
        Building building = building(company);
        String path = "/api/v1/buildings/" + building.getId() + "/images";

        // Another company's account is refused.
        assertThat(upload(path, outsider, "front.jpg", "image/jpeg").getStatus())
                .isBetween(400, 403);

        JsonNode first = json(upload(path, owner, "front.jpg", "image/jpeg"));
        JsonNode second = json(upload(path, owner, "tour.mp4", "video/mp4"));
        JsonNode images = second.get("images");
        assertThat(images).hasSize(2);
        String frontUrl = first.get("images").get(0).get("imageUrl").asText();
        assertThat(frontUrl).startsWith("/api/v1/uploads/buildings/" + building.getId() + "/");
        assertThat(onDisk(frontUrl)).isTrue();
        images.forEach(i -> stored.add(i.get("imageUrl").asText()));
        // The first picture is the primary one and comes first.
        assertThat(images.get(0).get("isPrimary").asBoolean()).isTrue();
        assertThat(images.get(1).get("isPrimary").asBoolean()).isFalse();

        // A text file is not a picture.
        assertThat(upload(path, owner, "notes.txt", "text/plain").getStatus()).isEqualTo(400);

        // Anyone sees them, on the building and in the list.
        JsonNode publicView =
                json(
                        mockMvc.perform(get("/api/v1/buildings/" + building.getId()))
                                .andReturn()
                                .getResponse());
        assertThat(publicView.get("images")).hasSize(2);

        // Removing the primary picture makes the next one primary, and deletes the file.
        String frontId = images.get(0).get("id").asText();
        JsonNode after =
                json(
                        mockMvc.perform(
                                        delete(path + "/" + frontId)
                                                .header("Authorization", bearer(owner)))
                                .andReturn()
                                .getResponse());
        assertThat(after.get("images")).hasSize(1);
        assertThat(after.get("images").get(0).get("isPrimary").asBoolean()).isTrue();
        assertThat(onDisk(frontUrl)).isFalse();
        assertThat(media.findByBuildingIdOrderByDisplayOrderAsc(building.getId())).hasSize(1);
    }

    private org.springframework.mock.web.MockHttpServletResponse upload(
            String path, User caller, String name, String type) throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", name, type, new byte[] {1, 2, 3});
        RequestPostProcessor auth =
                r -> {
                    r.addHeader("Authorization", bearer(caller));
                    return r;
                };
        return mockMvc.perform(multipart(path).file(file).with(auth)).andReturn().getResponse();
    }

    private JsonNode json(org.springframework.mock.web.MockHttpServletResponse r) throws Exception {
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return objectMapper.readTree(r.getContentAsString());
    }

    private boolean onDisk(String url) {
        try {
            return Files.exists(storage.resolveUploadPath(url));
        } catch (Exception gone) {
            return false;
        }
    }

    private String bearer(User caller) {
        return "Bearer "
                + jwtTokenProvider.generateToken(
                        caller.getId(),
                        caller.getEmail(),
                        List.of(PortalScope.REALTOR),
                        List.of("USER"),
                        caller.getOrganization().getId());
    }

    private Organization company(String name) {
        return organizations.save(
                Organization.builder()
                        .name(name + " " + System.nanoTime())
                        .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private User user(Organization org) {
        return users.save(
                User.builder()
                        .email("media-" + UUID.randomUUID() + "@example.com")
                        .passwordHash("x")
                        .firstName("Media")
                        .lastName("Test")
                        .status(User.UserStatus.ACTIVE)
                        .organization(org)
                        .build());
    }

    private Building building(Organization org) {
        return buildings.save(
                Building.builder()
                        .name("Media tower " + System.nanoTime())
                        .address("Piassa")
                        .city("Addis Ababa")
                        .country("Ethiopia")
                        .totalFloors(5)
                        .totalUnits(10)
                        .realEstateCompanyId(org.getId())
                        .buildingType(Building.BuildingType.MIXED_USE)
                        .status(Building.BuildingStatus.PLANNED)
                        .category(Building.BuildingCategory.FOR_SALE)
                        .isFullyFurnished(false)
                        .build());
    }
}
