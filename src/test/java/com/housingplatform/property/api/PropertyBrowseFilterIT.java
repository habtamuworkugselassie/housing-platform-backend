package com.housingplatform.property.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.repository.PropertyRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A visitor's price, rooms, area and sale/rental choices narrow the public property list in the
 * database, so the whole catalogue is considered, not only the rows one page happened to load.
 */
@AutoConfigureMockMvc
class PropertyBrowseFilterIT extends BaseIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired OrganizationRepository organizations;
    @Autowired PropertyRepository properties;

    @BeforeEach
    void seed() {
        Organization company =
                organizations.save(
                        Organization.builder()
                                .name("Filter Co " + System.nanoTime())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        save(
                company,
                "Villa Deluxe",
                Property.PropertyType.HOUSE,
                3,
                200.0,
                "5000000",
                Property.PropertyCategory.FOR_SALE);
        save(
                company,
                "Studio Rent",
                Property.PropertyType.HOUSE,
                1,
                50.0,
                "1000000",
                Property.PropertyCategory.FOR_RENTAL);
        save(
                company,
                "Mid Apartment",
                Property.PropertyType.APARTMENT,
                2,
                120.0,
                "3000000",
                Property.PropertyCategory.FOR_SALE);
    }

    private void save(
            Organization company,
            String title,
            Property.PropertyType type,
            int bedrooms,
            double area,
            String priceEtb,
            Property.PropertyCategory category) {
        properties.save(
                Property.builder()
                        .title(title)
                        .address("Piassa")
                        .city("Addis Ababa")
                        .country("Ethiopia")
                        .type(type)
                        .status(Property.PropertyStatus.AVAILABLE)
                        .verificationStatus(Property.VerificationStatus.VERIFIED)
                        .constructionStatus(Property.ConstructionStatus.READY_TO_MOVE)
                        .category(category)
                        .bedrooms(bedrooms)
                        .bathrooms(bedrooms)
                        .area(area)
                        .priceETB(new BigDecimal(priceEtb))
                        .realEstateCompanyId(company.getId())
                        .build());
    }

    @Test
    void minimumBedroomsKeepsOnlyRoomierProperties() throws Exception {
        mvc.perform(get("/api/v1/properties?bedrooms=2&size=50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", hasSize(2)))
                .andExpect(
                        jsonPath(
                                "$.content[*].title",
                                containsInAnyOrder("Villa Deluxe", "Mid Apartment")));
    }

    @Test
    void anAreaRangeKeepsOnlyPropertiesInside() throws Exception {
        mvc.perform(get("/api/v1/properties?minArea=100&maxArea=150&size=50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Mid Apartment")));
    }

    @Test
    void theCategoryKeepsOnlyRentals() throws Exception {
        mvc.perform(get("/api/v1/properties?category=FOR_RENTAL&size=50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Studio Rent")));
    }

    @Test
    void aPriceRangeKeepsOnlyPropertiesInside() throws Exception {
        mvc.perform(get("/api/v1/properties?minPrice=2000000&maxPrice=4000000&size=50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Mid Apartment")));
    }

    @Test
    void typeAndBedroomsNarrowTogether() throws Exception {
        mvc.perform(get("/api/v1/properties?type=HOUSE&bedrooms=3&size=50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Villa Deluxe")));
    }
}
