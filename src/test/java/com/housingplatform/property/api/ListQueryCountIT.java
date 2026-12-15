package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.media.repository.MediaAttachmentRepository;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.property.repository.PropertyRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The public property and building lists made a few database queries per record (pictures, review
 * figures, tour flag, and every property of the platform once per building): 129 queries for 30
 * properties, 135 for 3 buildings. They now make a fixed handful, however long the list.
 */
@AutoConfigureMockMvc
class ListQueryCountIT extends BaseIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired OrganizationRepository organizations;
    @Autowired PropertyRepository properties;
    @Autowired BuildingRepository buildings;
    @Autowired MediaAttachmentRepository media;
    @Autowired EntityManagerFactory entityManagerFactory;
    @Autowired EntityManager entityManager;

    @Test
    void listsMakeAFixedNumberOfQueriesWhateverTheirLength() throws Exception {
        for (int c = 0; c < 3; c++) {
            Organization company =
                    organizations.save(
                            Organization.builder()
                                    .name("Lists Co " + c + " " + System.nanoTime())
                                    .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                    .status(Organization.OrganizationStatus.APPROVED)
                                    .build());
            Building building =
                    buildings.save(
                            Building.builder()
                                    .name("Lists tower " + c + " " + System.nanoTime())
                                    .address("Piassa")
                                    .city("Addis Ababa")
                                    .country("Ethiopia")
                                    .totalFloors(5)
                                    .totalUnits(10)
                                    .realEstateCompanyId(company.getId())
                                    .buildingType(Building.BuildingType.MIXED_USE)
                                    .status(Building.BuildingStatus.PLANNED)
                                    .category(Building.BuildingCategory.FOR_SALE)
                                    .isFullyFurnished(false)
                                    .build());
            for (int i = 0; i < 10; i++) {
                Property property =
                        properties.save(
                                Property.builder()
                                        .title("Lists unit " + c + "-" + i)
                                        .address("Piassa")
                                        .city("Addis Ababa")
                                        .country("Ethiopia")
                                        .type(Property.PropertyType.SHOP)
                                        .status(Property.PropertyStatus.AVAILABLE)
                                        .verificationStatus(Property.VerificationStatus.VERIFIED)
                                        .constructionStatus(Property.ConstructionStatus.PLANNED)
                                        .category(Property.PropertyCategory.FOR_SALE)
                                        .priceETB(new BigDecimal("3000000"))
                                        .realEstateCompanyId(company.getId())
                                        .building(building)
                                        .build());
                for (int k = 0; k < 3; k++) {
                    media.save(
                            MediaAttachment.builder()
                                    .property(property)
                                    .imageUrl("/api/v1/uploads/properties/x/" + k + ".jpg")
                                    .displayOrder(k)
                                    .build());
                }
            }
        }
        entityManager.flush();

        assertThat(queries("/api/v1/properties?status=AVAILABLE&page=0&size=100")).isLessThan(20);
        assertThat(queries("/api/v1/buildings")).isLessThan(40);
    }

    private long queries(String url) throws Exception {
        entityManager.clear();
        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
        assertThat(mvc.perform(get(url)).andReturn().getResponse().getStatus()).isEqualTo(200);
        return stats.getPrepareStatementCount();
    }
}
