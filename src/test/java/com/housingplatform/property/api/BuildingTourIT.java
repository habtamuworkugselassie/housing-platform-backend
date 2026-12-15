package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * A building has a 360° tour like a property's: anyone reads it, its company adds, renames, moves
 * and deletes 360° photos and sets a link from a known tour site, and building responses say
 * whether there is one.
 */
@AutoConfigureMockMvc
class BuildingTourIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired BuildingRepository buildings;
    @Autowired MediaStorageService storage;

    private final List<String> stored = new ArrayList<>();

    @AfterEach
    void removeStoredFiles() {
        for (String url : stored) {
            try {
                storage.deleteByUrl(url);
            } catch (RuntimeException gone) {
                // already deleted by the test
            }
        }
    }

    @Test
    void theCompanyBuildsTheTourAndAnyoneSeesIt() throws Exception {
        Organization company = company("Tour Co");
        User owner = user(company);
        User outsider = user(company("Stranger Co"));
        Building building = building(company);
        String tour = "/api/v1/buildings/" + building.getId() + "/tour";

        JsonNode empty = json(mockMvc.perform(get(tour)).andReturn().getResponse());
        assertThat(empty.get("scenes")).isEmpty();
        assertThat(hasTour(building)).isFalse();

        // Another company is refused; a photo that is not 2:1 is refused.
        assertThat(addScene(tour, "Lobby", panorama(400, 200), outsider).getStatus())
                .isBetween(400, 403);
        assertThat(addScene(tour, "Lobby", panorama(300, 300), owner).getStatus()).isEqualTo(400);

        JsonNode lobby = json(addScene(tour, "Lobby", panorama(400, 200), owner));
        JsonNode roof = json(addScene(tour, "Roof terrace", panorama(410, 200), owner));
        roof.get("scenes").forEach(s -> stored.add(s.get("imageUrl").asText()));
        assertThat(lobby.get("scenes").get(0).get("imageUrl").asText())
                .startsWith("/api/v1/uploads/buildings/" + building.getId() + "/");
        assertThat(hasTour(building)).isTrue();

        // Move the roof terrace first and rename it.
        String roofId = roof.get("scenes").get(1).get("id").asText();
        JsonNode moved =
                json(
                        mockMvc.perform(
                                        auth(
                                                patch(tour + "/scenes/" + roofId)
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(
                                                                "{\"sortOrder\":0,\"title\":\"Roof\"}"),
                                                owner))
                                .andReturn()
                                .getResponse());
        assertThat(moved.get("scenes").get(0).get("title").asText()).isEqualTo("Roof");
        assertThat(moved.get("scenes").get(1).get("title").asText()).isEqualTo("Lobby");

        // A link from a known 360° site; any other is refused.
        assertThat(setLink(tour, "https://evil.example.com/tour", owner)).isEqualTo(400);
        assertThat(setLink(tour, "https://kuula.co/share/abc", owner)).isEqualTo(200);
        JsonNode linked = json(mockMvc.perform(get(tour)).andReturn().getResponse());
        assertThat(linked.get("externalUrl").asText()).isEqualTo("https://kuula.co/share/abc");

        // Deleting leaves the others in order.
        JsonNode after =
                json(
                        mockMvc.perform(auth(delete(tour + "/scenes/" + roofId), owner))
                                .andReturn()
                                .getResponse());
        assertThat(after.get("scenes")).hasSize(1);
        assertThat(after.get("scenes").get(0).get("sortOrder").asInt()).isZero();
    }

    private boolean hasTour(Building building) throws Exception {
        return json(mockMvc.perform(get("/api/v1/buildings/" + building.getId()))
                        .andReturn()
                        .getResponse())
                .get("hasVirtualTour")
                .asBoolean();
    }

    private MockHttpServletResponse addScene(
            String tour, String title, MockMultipartFile file, User caller) throws Exception {
        return mockMvc.perform(
                        auth(multipart(tour + "/scenes").file(file).param("title", title), caller))
                .andReturn()
                .getResponse();
    }

    private int setLink(String tour, String url, User caller) throws Exception {
        return mockMvc.perform(
                        auth(
                                put(tour)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        Map.of("externalUrl", url))),
                                caller))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, User caller) {
        return request.header(
                "Authorization",
                "Bearer "
                        + jwtTokenProvider.generateToken(
                                caller.getId(),
                                caller.getEmail(),
                                List.of(PortalScope.REALTOR),
                                List.of("USER"),
                                caller.getOrganization().getId()));
    }

    private JsonNode json(MockHttpServletResponse r) throws Exception {
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return objectMapper.readTree(r.getContentAsString());
    }

    private static MockMultipartFile panorama(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return new MockMultipartFile("file", "pano.png", "image/png", out.toByteArray());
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
                        .email("btour-" + UUID.randomUUID() + "@example.com")
                        .passwordHash("x")
                        .firstName("Tour")
                        .lastName("Test")
                        .status(User.UserStatus.ACTIVE)
                        .organization(org)
                        .build());
    }

    private Building building(Organization org) {
        return buildings.save(
                Building.builder()
                        .name("Tour tower " + System.nanoTime())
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
