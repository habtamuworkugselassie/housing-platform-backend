package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.media.repository.MediaAttachmentRepository;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.domain.Review;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deleting a property or a building, as the owning company's own account, as another company's
 * account and as an admin. A property with pictures and a review is deleted with them; one with a
 * purchase order is kept for the buyer's record. A building is deleted with its properties.
 */
@AutoConfigureMockMvc
// Each request runs in its own transaction, as in production, so a refused delete is seen to roll
// back and a delete sees what earlier saves wrote.
@org.springframework.transaction.annotation.Transactional(
        propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
class PropertyAndBuildingDeleteIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired PropertyRepository properties;
    @Autowired BuildingRepository buildings;
    @Autowired MediaAttachmentRepository media;
    @Autowired PropertyPurchaseOrderRepository orders;
    @Autowired EntityManager entityManager;
    @Autowired TransactionTemplate tx;

    private final List<Organization> madeCompanies = new java.util.ArrayList<>();
    private final List<User> madeUsers = new java.util.ArrayList<>();

    /** Nothing this test committed is left for the next test, which shares the database. */
    @org.junit.jupiter.api.AfterEach
    void removeWhatWasMade() {
        for (Organization org : madeCompanies) {
            orders.deleteAll(
                    orders.findAll().stream()
                            .filter(o -> org.getId().equals(o.getRealEstateCompanyId()))
                            .toList());
            properties.deleteAll(properties.findByRealEstateCompanyId(org.getId()));
            buildings.deleteAll(buildings.findByRealEstateCompanyId(org.getId()));
        }
        tx.executeWithoutResult(
                s ->
                        entityManager
                                .createQuery("delete from Review r where r.user.id in :ids")
                                .setParameter("ids", madeUsers.stream().map(User::getId).toList())
                                .executeUpdate());
        users.deleteAll(madeUsers);
        organizations.deleteAll(madeCompanies);
    }

    @Test
    void theCompanyDeletesItsPropertyWithItsPicturesAndReviewsAndNoOtherCompanyCan()
            throws Exception {
        Organization company = company("Owner Co");
        User owner = user(company);
        User outsider = user(company("Other Co"));
        Building building = building(company);
        Property property = property(company, building);
        media.save(
                MediaAttachment.builder()
                        .property(property)
                        .imageUrl("/api/v1/uploads/properties/x/a.jpg")
                        .displayOrder(0)
                        .build());
        tx.executeWithoutResult(
                s ->
                        entityManager.persist(
                                Review.builder()
                                        .property(
                                                entityManager.find(
                                                        Property.class, property.getId()))
                                        .user(entityManager.find(User.class, outsider.getId()))
                                        .rating(4)
                                        .build()));
        String path = "/api/v1/properties/" + property.getId();

        // Another company's account used to pass every check: it had no agent record.
        assertThat(status(path, outsider)).isBetween(400, 403);
        assertThat(properties.existsById(property.getId())).isTrue();

        assertThat(status(path, owner)).isEqualTo(204);
        assertThat(properties.existsById(property.getId())).isFalse();
        assertThat(media.findByPropertyIdOrderByDisplayOrderAsc(property.getId())).isEmpty();
        assertThat(buildings.existsById(building.getId())).isTrue();
    }

    @Test
    void aPropertyWithAPurchaseOrderIsKeptAndTheReasonGiven() throws Exception {
        Organization company = company("Ordered Co");
        Property property = property(company, null);
        order(company, property);

        var response =
                mockMvc.perform(
                                delete("/api/v1/properties/" + property.getId())
                                        .header("Authorization", "Bearer " + adminToken()))
                        .andReturn()
                        .getResponse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("Withdrawn");
        assertThat(properties.existsById(property.getId())).isTrue();
    }

    @Test
    void aBuildingIsDeletedWithItsPropertiesUnlessOneHasAPurchaseOrder() throws Exception {
        Organization company = company("Builder Co");
        User owner = user(company);
        User outsider = user(company("Stranger Co"));

        Building building = building(company);
        Property unit1 = property(company, building);
        Property unit2 = property(company, building);
        Property elsewhere = property(company, null);
        String path = "/api/v1/buildings/" + building.getId() + "/companies/" + company.getId();
        // The company in the address is the owner's, but the caller is not of that company.
        assertThat(status(path, outsider)).isBetween(400, 403);
        assertThat(buildings.existsById(building.getId())).isTrue();

        assertThat(status(path, owner)).isEqualTo(204);
        assertThat(buildings.existsById(building.getId())).isFalse();
        assertThat(properties.findAllById(List.of(unit1.getId(), unit2.getId()))).isEmpty();
        assertThat(properties.existsById(elsewhere.getId())).isTrue();

        // A unit with a purchase order stops the delete, and nothing is deleted.
        Building ordered = building(company);
        Property free = property(company, ordered);
        Property sold = property(company, ordered);
        order(company, sold);
        assertThat(
                        status(
                                "/api/v1/buildings/"
                                        + ordered.getId()
                                        + "/companies/"
                                        + company.getId(),
                                owner))
                .isEqualTo(400);
        assertThat(buildings.existsById(ordered.getId())).isTrue();
        assertThat(properties.findAllById(List.of(free.getId(), sold.getId()))).hasSize(2);
    }

    private void order(Organization company, Property property) {
        orders.save(
                PropertyPurchaseOrder.builder()
                        .orderNumber("PO-DEL-" + System.nanoTime())
                        .propertyId(property.getId())
                        .buyerId(user(null).getId())
                        .realEstateCompanyId(company.getId())
                        .contactPhone("+251911000000")
                        .purchaseType(PropertyPurchaseOrder.PurchaseType.values()[0])
                        .status(PropertyPurchaseOrder.PurchaseOrderStatus.values()[0])
                        .listedPrice(new BigDecimal("1000000"))
                        .currency(com.housingplatform.shared.domain.Currency.ETB)
                        .build());
    }

    private int status(String path, User caller) throws Exception {
        String token =
                jwtTokenProvider.generateToken(
                        caller.getId(),
                        caller.getEmail(),
                        List.of(PortalScope.REALTOR),
                        List.of("USER"),
                        caller.getOrganization() == null ? null : caller.getOrganization().getId());
        return mockMvc.perform(delete(path).header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private String adminToken() {
        return jwtTokenProvider.generateToken(
                user(null).getId(),
                "admin-delete@example.com",
                List.of(PortalScope.ADMIN),
                List.of("ADMIN"));
    }

    private Organization company(String name) {
        return remember(
                madeCompanies,
                organizations.save(
                        Organization.builder()
                                .name(name + " " + System.nanoTime())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build()));
    }

    private static <T> T remember(List<T> made, T saved) {
        made.add(saved);
        return saved;
    }

    /** A company's own account: signs in for the company, has no agent record. */
    private User user(Organization org) {
        return remember(
                madeUsers,
                users.save(
                        User.builder()
                                .email("delete-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Delete")
                                .lastName("Test")
                                .status(User.UserStatus.ACTIVE)
                                .organization(org)
                                .build()));
    }

    private Building building(Organization org) {
        return buildings.save(
                Building.builder()
                        .name("Tower " + System.nanoTime())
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

    private Property property(Organization org, Building building) {
        return properties.save(
                Property.builder()
                        .title("Unit " + System.nanoTime())
                        .address("Piassa")
                        .city("Addis Ababa")
                        .country("Ethiopia")
                        .type(Property.PropertyType.SHOP)
                        .status(Property.PropertyStatus.AVAILABLE)
                        .verificationStatus(Property.VerificationStatus.VERIFIED)
                        .constructionStatus(Property.ConstructionStatus.PLANNED)
                        .category(Property.PropertyCategory.FOR_SALE)
                        .priceETB(new BigDecimal("3000000"))
                        .area(12.0)
                        .realEstateCompanyId(org.getId())
                        .building(building)
                        .build());
    }
}
