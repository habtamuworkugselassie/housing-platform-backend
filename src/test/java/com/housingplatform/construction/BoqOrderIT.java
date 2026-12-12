package com.housingplatform.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.MaterialInventory;
import com.housingplatform.construction.domain.MaterialOrder;
import com.housingplatform.construction.dto.BillOfQuantitiesRequest;
import com.housingplatform.construction.dto.BillOfQuantitiesResponse;
import com.housingplatform.construction.dto.BoQItemRequest;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.repository.MaterialInventoryRepository;
import com.housingplatform.construction.service.BillOfQuantitiesService;
import com.housingplatform.construction.service.MaterialOrderService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.BoqOrderService;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** A developer orders a project's bill of quantities straight from the suppliers. */
class BoqOrderIT extends BaseIntegrationTest {

    @Autowired BillOfQuantitiesService boqs;
    @Autowired BoqOrderService boqOrders;
    @Autowired ProductOrderService orders;
    @Autowired ConstructionProjectRepository projects;
    @Autowired OrganizationRepository organizations;
    @Autowired MarketCategoryService categories;
    @Autowired MaterialOrderService materialOrders;
    @Autowired MaterialInventoryRepository inventories;
    @Autowired MarketListingRepository listings;

    private Organization developer;
    private Organization derba;
    private Organization steel;
    private ConstructionProject project;
    private BillOfQuantitiesResponse boq;
    private final UUID siteEngineer = UUID.randomUUID();

    private Organization org(String name, Organization.OrganizationType type) {
        return organizations.save(
                Organization.builder()
                        .name(name)
                        .registrationNumber("REG-" + UUID.randomUUID())
                        .type(type)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .build());
    }

    private MarketListing listing(Organization seller, String slug, String title, String price) {
        MarketCategory cat = categories.loadBySlug(slug);
        return listings.save(
                MarketListing.builder()
                        .organization(seller)
                        .category(cat)
                        .kind(cat.getKind())
                        .title(title)
                        .slug(slug + "-" + UUID.randomUUID())
                        .priceModel(MarketListing.PriceModel.PER_UNIT)
                        .unitPrice(new BigDecimal(price))
                        .vatInclusive(false)
                        .unit("unit")
                        .status(MarketListing.Status.PUBLISHED)
                        .build());
    }

    private BoQItemRequest line(MarketListing l, String qty) {
        BoQItemRequest r = new BoQItemRequest();
        r.setListingId(l.getId());
        r.setQuantity(new BigDecimal(qty));
        return r;
    }

    @BeforeEach
    void setUp() {
        categories.seedIfMissing();
        developer = org("Ayat Real Estate", Organization.OrganizationType.REAL_ESTATE_COMPANY);
        derba = org("Derba Distributors", Organization.OrganizationType.SUPPLIER);
        steel = org("Habesha Steel", Organization.OrganizationType.SUPPLIER);
        MarketListing cement = listing(derba, "materials-cement", "Derba OPC 42.5N", "1000.00");
        MarketListing rebar = listing(steel, "materials-cement", "Rebar 12mm", "500.00");
        project =
                projects.save(
                        ConstructionProject.builder()
                                .name("Ayat Phase 3")
                                .realEstateCompanyId(developer.getId())
                                .status(ConstructionProject.ProjectStatus.PLANNING)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .currency(Currency.ETB)
                                .locationAddress("Plot 14, Block C")
                                .locationCity("Addis Ababa")
                                .build());
        ConstructionTestAuth.signIn(UUID.randomUUID(), developer.getId(), "realtor");
        BillOfQuantitiesRequest req = new BillOfQuantitiesRequest();
        req.setName("Block C structure");
        req.setProjectId(project.getId());
        BoQItemRequest manual = new BoQItemRequest();
        manual.setItemName("Site clearance");
        manual.setUnit("m2");
        manual.setQuantity(new BigDecimal("10"));
        manual.setUnitPrice(new BigDecimal("85"));
        req.setItems(List.of(line(cement, "400"), line(rebar, "100"), manual));
        boq = boqs.createBoQ(req);
    }

    @AfterEach
    void tearDown() {
        ConstructionTestAuth.clear();
    }

    private BoqOrderRequest request(BoqOrderLine... lines) {
        BoqOrderRequest r = new BoqOrderRequest();
        r.setBoqId(boq.getId());
        r.setLines(List.of(lines));
        r.setPaymentMethod(ProductOrder.PaymentMethod.ON_DELIVERY);
        return r;
    }

    private BoqOrderLine ask(int index, String qty) {
        BoqOrderLine l = new BoqOrderLine();
        l.setBoqItemId(boq.getItems().get(index).getId());
        l.setQuantity(new BigDecimal(qty));
        return l;
    }

    @Test
    void oneOrderPerSupplierTiedToTheProjectAndTrackedOnTheBill() {
        BoqOrderResponse res = boqOrders.order(request(ask(0, "150"), ask(1, "40")));

        assertThat(res.getOrders()).hasSize(2);
        assertThat(res.getOrders())
                .allSatisfy(
                        o -> {
                            assertThat(o.getProjectId()).isEqualTo(project.getId());
                            assertThat(o.getProjectName()).isEqualTo("Ayat Phase 3");
                            assertThat(o.getBoqId()).isEqualTo(boq.getId());
                            assertThat(o.getDeliveryAddress())
                                    .isEqualTo("Plot 14, Block C, Addis Ababa");
                            assertThat(o.getItems().get(0).getBoqItemId()).isNotNull();
                        });
        assertThat(res.getTotal()).isPositive();
        assertThat(boqOrders.order(request(ask(0, "10"))).getOrders()).hasSize(1);

        var items = boqs.getBoQById(boq.getId()).getItems();
        assertThat(items.get(0).getOrderedQuantity()).isEqualByComparingTo("160");
        assertThat(items.get(1).getOrderedQuantity()).isEqualByComparingTo("40");
        assertThat(items.get(0).getDeliveredQuantity()).isEqualByComparingTo("0");
        assertThat(orders.forProject(project.getId())).hasSize(3);
        // each marketplace order has a material order beside it, visible to the developer without
        // filters
        var mine =
                materialOrders.getMyOrders(
                        null, org.springframework.data.domain.PageRequest.of(0, 20));
        assertThat(mine.getTotalElements()).isEqualTo(3);
        assertThat(mine.getContent())
                .allSatisfy(
                        m ->
                                assertThat(m.getStatus())
                                        .isEqualTo(
                                                com.housingplatform.construction.domain
                                                        .MaterialOrder.OrderStatus.PENDING));
        assertThat(orders.forMyProjects()).hasSize(3);
        var stock = orders.projectStock();
        assertThat(stock).hasSize(2);
        assertThat(
                        stock.stream()
                                .filter(r -> r.getTitle().startsWith("Derba"))
                                .findFirst()
                                .orElseThrow()
                                .getOnTheWay())
                .isEqualByComparingTo("160");
        assertThat(stock).allSatisfy(r -> assertThat(r.getReceived()).isEqualByComparingTo("0"));
    }

    @Test
    void cannotOrderMoreThanIsLeftOrAUnlinkedLine() {
        boqOrders.order(request(ask(0, "390")));
        assertThatThrownBy(() -> boqOrders.order(request(ask(0, "11"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("left to order");
        assertThatThrownBy(() -> boqOrders.order(request(ask(2, "1"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not linked");
        // all-or-nothing: the valid first line is not placed when the second fails
        int before = orders.forProject(project.getId()).size();
        assertThatThrownBy(() -> boqOrders.order(request(ask(1, "5"), ask(2, "1"))))
                .isInstanceOf(BusinessException.class);
        assertThat(orders.forProject(project.getId())).hasSize(before);
    }

    @Test
    void rejectedOrdersFreeTheQuantityAndTheProjectTeamConfirmsDelivery() {
        BoqOrderResponse res = boqOrders.order(request(ask(0, "400")));
        UUID orderId = res.getOrders().get(0).getId();

        ConstructionTestAuth.signIn(UUID.randomUUID(), derba.getId(), "supplier");
        orders.reject(orderId, "Out of stock");
        ConstructionTestAuth.signIn(UUID.randomUUID(), developer.getId(), "realtor");
        assertThat(boqs.getBoQById(boq.getId()).getItems().get(0).getOrderedQuantity())
                .isEqualByComparingTo("0");

        UUID again = boqOrders.order(request(ask(0, "400"))).getOrders().get(0).getId();
        ConstructionTestAuth.signIn(UUID.randomUUID(), derba.getId(), "supplier");
        orders.accept(again, null);
        orders.dispatch(again, null);

        // another user of the developer company, not the buyer, sees and confirms the delivery
        ConstructionTestAuth.signIn(siteEngineer, developer.getId(), "realtor");
        assertThat(orders.one(again).getActions()).contains("confirmDelivery");
        orders.confirmDelivery(again, "Received on site");
        assertThat(
                        materialOrders
                                .getMyOrders(
                                        MaterialOrder.OrderStatus.DELIVERED,
                                        org.springframework.data.domain.PageRequest.of(0, 20))
                                .getTotalElements())
                .isEqualTo(1);
        assertThat(boqs.getBoQById(boq.getId()).getItems().get(0).getDeliveredQuantity())
                .isEqualByComparingTo("400");
        var stock = inventories.findByProjectId(project.getId());
        assertThat(stock).hasSize(1);
        assertThat(stock.get(0).getQuantity()).isEqualByComparingTo("400");
        assertThat(stock.get(0).getStatus()).isEqualTo(MaterialInventory.InventoryStatus.IN_STOCK);
        assertThat(stock.get(0).getTotalValue()).isEqualByComparingTo("400000.00");
    }

    @Test
    void outsidersCannotOrderFromAProjectsBill() {
        ConstructionTestAuth.signIn(UUID.randomUUID(), steel.getId(), "supplier");
        assertThatThrownBy(() -> boqOrders.order(request(ask(0, "1"))))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> orders.forProject(project.getId()))
                .isInstanceOf(RuntimeException.class);
    }
}
