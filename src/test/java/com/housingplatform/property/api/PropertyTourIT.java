package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The 360-degree tour API end to end: anyone may read a tour; only the property's company (or an
 * admin) may change it; uploads must be 2:1 panoramas within the size limit; external links must
 * come from a known 360-degree host; and property responses say whether there is a tour.
 */
@AutoConfigureMockMvc
class PropertyTourIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired RealEstateAgentRepository agents;
    @Autowired PropertyRepository properties;
    @Autowired MediaStorageService storage;

    private Property property;
    private String companyToken;
    private String otherCompanyToken;
    private final List<String> storedUrls = new java.util.ArrayList<>();

    @BeforeEach
    void setUp() {
        Organization company = company("Tour Co");
        Organization other = company("Other Co");
        RealEstateAgent companyAgent = agent(company);
        RealEstateAgent otherAgent = agent(other);
        property =
                properties.save(
                        Property.builder()
                                .title("Bole apartment")
                                .address("Bole Road")
                                .city("Addis Ababa")
                                .country("Ethiopia")
                                .type(Property.PropertyType.APARTMENT)
                                .status(Property.PropertyStatus.AVAILABLE)
                                .verificationStatus(Property.VerificationStatus.VERIFIED)
                                .constructionStatus(Property.ConstructionStatus.READY_TO_MOVE)
                                .category(Property.PropertyCategory.FOR_SALE)
                                .priceETB(BigDecimal.valueOf(5_000_000))
                                .realEstateCompanyId(company.getId())
                                .agentId(companyAgent.getId())
                                .build());
        companyToken = token(companyAgent.getUser().getId(), PortalScope.REALTOR);
        otherCompanyToken = token(otherAgent.getUser().getId(), PortalScope.REALTOR);
    }

    @AfterEach
    void removeStoredFiles() {
        storedUrls.forEach(storage::deleteByUrl);
    }

    @Test
    void anyoneCanReadATourWithoutSigningIn() throws Exception {
        mockMvc.perform(get(tourPath()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalUrl").doesNotExist())
                .andExpect(jsonPath("$.scenes").isArray())
                .andExpect(jsonPath("$.scenes.length()").value(0));

        mockMvc.perform(get("/api/v1/properties/" + UUID.randomUUID() + "/tour"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theCompanyAddsRenamesReordersAndDeletesScenes() throws Exception {
        JsonNode tour = addScene("Living room", panorama(400, 200), companyToken);
        assertThat(tour.get("scenes")).hasSize(1);
        JsonNode living = tour.get("scenes").get(0);
        assertThat(living.get("title").asText()).isEqualTo("Living room");
        assertThat(living.get("sortOrder").asInt()).isZero();
        assertThat(living.get("imageUrl").asText())
                .startsWith("/api/v1/uploads/properties/" + property.getId() + "/")
                .endsWith(".png");
        assertThat(Files.exists(storage.resolveUploadPath(living.get("imageUrl").asText())))
                .isTrue();

        tour = addScene("Kitchen", panorama(410, 200), companyToken);
        assertThat(titles(tour)).containsExactly("Living room", "Kitchen");
        String kitchenId = tour.get("scenes").get(1).get("id").asText();
        String livingId = living.get("id").asText();

        // Rename and aim.
        tour =
                json(
                        mockMvc.perform(
                                        auth(
                                                patch(scenePath(livingId))
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(
                                                                "{\"title\":\"  Salon \",\"initialYaw\":1.5}"),
                                                companyToken))
                                .andExpect(status().isOk())
                                .andReturn());
        assertThat(titles(tour)).containsExactly("Salon", "Kitchen");
        assertThat(tour.get("scenes").get(0).get("initialYaw").asDouble()).isEqualTo(1.5);

        // Move the kitchen up: it takes position 0 and the salon moves down.
        tour =
                json(
                        mockMvc.perform(
                                        auth(
                                                patch(scenePath(kitchenId))
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content("{\"sortOrder\":0}"),
                                                companyToken))
                                .andExpect(status().isOk())
                                .andReturn());
        assertThat(titles(tour)).containsExactly("Kitchen", "Salon");
        assertThat(tour.get("scenes").get(0).get("sortOrder").asInt()).isZero();
        assertThat(tour.get("scenes").get(1).get("sortOrder").asInt()).isEqualTo(1);

        // The public read shows the same order.
        assertThat(titles(json(mockMvc.perform(get(tourPath())).andReturn())))
                .containsExactly("Kitchen", "Salon");

        // Delete the kitchen: its file goes too and the salon is renumbered.
        String kitchenUrl = tour.get("scenes").get(0).get("imageUrl").asText();
        tour =
                json(
                        mockMvc.perform(auth(delete(scenePath(kitchenId)), companyToken))
                                .andExpect(status().isOk())
                                .andReturn());
        assertThat(titles(tour)).containsExactly("Salon");
        assertThat(tour.get("scenes").get(0).get("sortOrder").asInt()).isZero();
        assertThatThrownBy(() -> storage.resolveUploadPath(kitchenUrl))
                .isInstanceOf(java.io.FileNotFoundException.class);
    }

    @Test
    void anotherCompanyOrABuyerIsRefused() throws Exception {
        String buyerToken = token(UUID.randomUUID(), PortalScope.BUYER);
        JsonNode tour = addScene("Living room", panorama(400, 200), companyToken);
        String sceneId = tour.get("scenes").get(0).get("id").asText();

        for (String token : List.of(otherCompanyToken, buyerToken)) {
            assertThat(
                            mockMvc.perform(
                                            auth(
                                                    multipart(tourPath() + "/scenes")
                                                            .file(panorama(400, 200))
                                                            .param("title", "Hall"),
                                                    token))
                                    .andReturn()
                                    .getResponse()
                                    .getStatus())
                    .isEqualTo(403);
            assertThat(
                            statusOf(
                                    auth(
                                            patch(scenePath(sceneId))
                                                    .contentType(MediaType.APPLICATION_JSON)
                                                    .content("{\"title\":\"Mine\"}"),
                                            token)))
                    .isEqualTo(403);
            assertThat(statusOf(auth(delete(scenePath(sceneId)), token))).isEqualTo(403);
            assertThat(
                            statusOf(
                                    auth(
                                            put(tourPath())
                                                    .contentType(MediaType.APPLICATION_JSON)
                                                    .content(
                                                            "{\"externalUrl\":\"https://kuula.co/share/x\"}"),
                                            token)))
                    .isEqualTo(403);
        }
        // Signed out: 401.
        assertThat(statusOf(delete(scenePath(sceneId)))).isEqualTo(401);

        JsonNode after = json(mockMvc.perform(get(tourPath())).andReturn());
        assertThat(titles(after)).containsExactly("Living room");
        assertThat(after.get("externalUrl").isNull()).isTrue();
    }

    @Test
    void anAdminMayChangeAnyTour() throws Exception {
        String adminToken = token(UUID.randomUUID(), PortalScope.ADMIN);
        JsonNode tour = addScene("Terrace", panorama(400, 200), adminToken);
        assertThat(titles(tour)).containsExactly("Terrace");
    }

    @Test
    void onlyTwoToOnePanoramasWithinTheSizeLimitAreAccepted() throws Exception {
        MvcResult square =
                mockMvc.perform(
                                auth(
                                        multipart(tourPath() + "/scenes")
                                                .file(panorama(300, 300))
                                                .param("title", "Hall"),
                                        companyToken))
                        .andExpect(status().isBadRequest())
                        .andReturn();
        assertThat(square.getResponse().getContentAsString())
                .contains("twice as wide as it is high");

        MockMultipartFile notImage =
                new MockMultipartFile("file", "notes.txt", "text/plain", "hello".getBytes());
        assertThat(
                        mockMvc.perform(
                                        auth(
                                                multipart(tourPath() + "/scenes")
                                                        .file(notImage)
                                                        .param("title", "Hall"),
                                                companyToken))
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(400);

        byte[] big = new byte[25 * 1024 * 1024 + 1];
        byte[] png = panorama(400, 200).getBytes();
        System.arraycopy(png, 0, big, 0, png.length);
        MockMultipartFile tooBig = new MockMultipartFile("file", "big.png", "image/png", big);
        MvcResult bigResult =
                mockMvc.perform(
                                auth(
                                        multipart(tourPath() + "/scenes")
                                                .file(tooBig)
                                                .param("title", "Hall"),
                                        companyToken))
                        .andExpect(status().isBadRequest())
                        .andReturn();
        assertThat(bigResult.getResponse().getContentAsString()).contains("25 MB");

        assertThat(
                        mockMvc.perform(
                                        auth(
                                                multipart(tourPath() + "/scenes")
                                                        .file(panorama(400, 200))
                                                        .param("title", "x".repeat(81)),
                                                companyToken))
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(400);

        assertThat(json(mockMvc.perform(get(tourPath())).andReturn()).get("scenes")).isEmpty();
    }

    @Test
    void theExternalLinkMustComeFromAKnown360Host() throws Exception {
        assertThat(setLink("https://evil.example.com/tour")).isEqualTo(400);
        assertThat(setLink("http://kuula.co/share/abc")).isEqualTo(400);
        assertThat(setLink("https://kuula.co.evil.com/share/abc")).isEqualTo(400);

        assertThat(setLink("https://kuula.co/share/abc")).isEqualTo(200);
        JsonNode tour = json(mockMvc.perform(get(tourPath())).andReturn());
        assertThat(tour.get("externalUrl").asText()).isEqualTo("https://kuula.co/share/abc");

        assertThat(setLink("  ")).isEqualTo(200);
        tour = json(mockMvc.perform(get(tourPath())).andReturn());
        assertThat(tour.get("externalUrl").isNull()).isTrue();
    }

    @Test
    void propertyResponsesSayWhetherThereIsATour() throws Exception {
        String detail = "/api/v1/properties/" + property.getId();
        mockMvc.perform(get(detail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasVirtualTour").value(false));

        assertThat(setLink("https://my.matterport.com/show/?m=abc")).isEqualTo(200);
        mockMvc.perform(get(detail)).andExpect(jsonPath("$.hasVirtualTour").value(true));

        assertThat(setLink(null)).isEqualTo(200);
        mockMvc.perform(get(detail)).andExpect(jsonPath("$.hasVirtualTour").value(false));

        addScene("Living room", panorama(400, 200), companyToken);
        mockMvc.perform(get(detail)).andExpect(jsonPath("$.hasVirtualTour").value(true));
        mockMvc.perform(auth(get("/api/v1/properties/my-organization"), companyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].hasVirtualTour").value(true));
    }

    // ------------------------------------------------------------------ helpers

    private int setLink(String url) throws Exception {
        String body =
                url == null
                        ? "{\"externalUrl\":null}"
                        : objectMapper.writeValueAsString(java.util.Map.of("externalUrl", url));
        return statusOf(
                auth(
                        put(tourPath()).contentType(MediaType.APPLICATION_JSON).content(body),
                        companyToken));
    }

    private JsonNode addScene(String title, MockMultipartFile file, String token) throws Exception {
        MvcResult result =
                mockMvc.perform(
                                auth(
                                        multipart(tourPath() + "/scenes")
                                                .file(file)
                                                .param("title", title),
                                        token))
                        .andExpect(status().isOk())
                        .andReturn();
        JsonNode tour = json(result);
        tour.get("scenes").forEach(s -> storedUrls.add(s.get("imageUrl").asText()));
        return tour;
    }

    private int statusOf(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    private static MockHttpServletRequestBuilder auth(
            MockHttpServletRequestBuilder request, String token) {
        return request.header("Authorization", "Bearer " + token);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static List<String> titles(JsonNode tour) {
        List<String> titles = new java.util.ArrayList<>();
        tour.get("scenes").forEach(s -> titles.add(s.get("title").asText()));
        return titles;
    }

    private String tourPath() {
        return "/api/v1/properties/" + property.getId() + "/tour";
    }

    private String scenePath(String sceneId) {
        return tourPath() + "/scenes/" + sceneId;
    }

    private static MockMultipartFile panorama(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return new MockMultipartFile("file", "pano.png", "image/png", out.toByteArray());
    }

    private String token(UUID userId, String scope) {
        return jwtTokenProvider.generateToken(
                userId, "tour-test@example.com", List.of(scope), List.of("USER"));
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
                                .email("tour-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Tour")
                                .lastName("Agent")
                                .status(User.UserStatus.ACTIVE)
                                .organization(org)
                                .build());
        return agents.save(
                RealEstateAgent.builder()
                        .user(user)
                        .organization(org)
                        .status(RealEstateAgent.AgentStatus.ACTIVE)
                        .isSuperAgent(true)
                        .build());
    }
}
