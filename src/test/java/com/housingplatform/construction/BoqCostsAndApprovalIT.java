package com.housingplatform.construction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.domain.BoqRateComponent;
import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.dto.BillOfQuantitiesRequest;
import com.housingplatform.construction.dto.BillOfQuantitiesResponse;
import com.housingplatform.construction.dto.BoQItemRequest;
import com.housingplatform.construction.dto.BoqCostSummary;
import com.housingplatform.construction.dto.BoqRateComponentRequest;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.service.BillOfQuantitiesService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A bill in sections, priced from its cost parts, summed by the server and approved by a second
 * person.
 */
class BoqCostsAndApprovalIT extends BaseIntegrationTest {

    @Autowired BillOfQuantitiesService boqs;
    @Autowired ConstructionProjectRepository projects;
    @Autowired ConstructionPhaseRepository phases;
    @Autowired OrganizationRepository organizations;

    private Organization developer;
    private ConstructionProject project;
    private ConstructionPhase foundation;
    private ConstructionPhase structure;
    private final UUID preparer = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        developer =
                organizations.save(
                        Organization.builder()
                                .name("Ayat Real Estate")
                                .registrationNumber("REG-" + UUID.randomUUID())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        project =
                projects.save(
                        ConstructionProject.builder()
                                .name("Ayat Phase 3")
                                .realEstateCompanyId(developer.getId())
                                .status(ConstructionProject.ProjectStatus.PLANNING)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .currency(Currency.ETB)
                                .build());
        foundation = phase("Foundation", 1, new BigDecimal("5"));
        structure = phase("Structure", 2, null);
        ConstructionTestAuth.signIn(preparer, developer.getId(), "realtor");
    }

    @AfterEach
    void tearDown() {
        ConstructionTestAuth.clear();
    }

    private ConstructionPhase phase(String name, int seq, BigDecimal budget) {
        return phases.save(
                ConstructionPhase.builder()
                        .project(project)
                        .name(name)
                        .status(ConstructionPhase.PhaseStatus.NOT_STARTED)
                        .type(ConstructionPhase.PhaseType.OTHER)
                        .sequence(seq)
                        .budget(budget)
                        .build());
    }

    private static BoQItemRequest line(
            String section, String name, String qty, String price, UUID phaseId) {
        BoQItemRequest r = new BoQItemRequest();
        r.setSection(section);
        r.setItemName(name);
        r.setUnit("m3");
        r.setQuantity(new BigDecimal(qty));
        r.setUnitPrice(price == null ? null : new BigDecimal(price));
        r.setPhaseId(phaseId);
        return r;
    }

    private static BoqRateComponentRequest part(
            BoqRateComponent.Kind kind, String what, String perUnit, String rate) {
        BoqRateComponentRequest c = new BoqRateComponentRequest();
        c.setKind(kind);
        c.setDescription(what);
        c.setQuantityPerUnit(new BigDecimal(perUnit));
        c.setRate(new BigDecimal(rate));
        return c;
    }

    private BillOfQuantitiesRequest bill(BoQItemRequest... lines) {
        BillOfQuantitiesRequest r = new BillOfQuantitiesRequest();
        r.setName("Block C");
        r.setProjectId(project.getId());
        r.setOverheadPercent(new BigDecimal("10"));
        r.setProfitPercent(new BigDecimal("5"));
        r.setContingencyPercent(new BigDecimal("5"));
        r.setItems(List.of(lines));
        return r;
    }

    private BillOfQuantitiesRequest sample() {
        BoQItemRequest footing =
                line("Substructure", "Footing concrete", "10", null, foundation.getId());
        footing.setComponents(
                List.of(
                        part(BoqRateComponent.Kind.MATERIAL, "Cement", "7", "1000"),
                        part(BoqRateComponent.Kind.LABOUR, "Mason", "2.5", "200")));
        BoQItemRequest excavation =
                line("Substructure", "Excavation", "100", "50", foundation.getId());
        BoQItemRequest columns = line("Concrete work", "Columns", "4", "9000", structure.getId());
        BoQItemRequest sum = line(null, "Lift installation", "1", "200000", null);
        sum.setKind(BoQItem.Kind.PROVISIONAL_SUM);
        return bill(footing, excavation, columns, sum);
    }

    @Test
    void linesAreNumberedPricedFromTheirPartsAndSummedByTheServer() {
        BillOfQuantitiesResponse b = boqs.createBoQ(sample());

        assertThat(b.getItems())
                .extracting("itemNumber")
                .containsExactly("1.01", "1.02", "2.01", "4");
        // 7 bags x 1000 + 2.5 hours x 200 = 7500 a m3; 10 m3.
        assertThat(b.getItems().get(0).getUnitPrice()).isEqualByComparingTo("7500");
        assertThat(b.getItems().get(0).getTotalPrice()).isEqualByComparingTo("75000");
        assertThat(b.getItems().get(0).getComponents()).hasSize(2);
        assertThat(b.getItems().get(0).getPhaseName()).isEqualTo("Foundation");

        BoqCostSummary s = b.getSummary();
        // Lines: 75000 + 5000 + 36000 measured, 200000 set aside.
        assertThat(s.measured()).isEqualByComparingTo("116000");
        assertThat(s.provisionalSums()).isEqualByComparingTo("200000");
        assertThat(s.lines()).isEqualByComparingTo("316000");
        assertThat(s.overhead()).isEqualByComparingTo("31600");
        assertThat(s.profit()).isEqualByComparingTo("15800");
        assertThat(s.contingency()).isEqualByComparingTo("15800");
        assertThat(s.total()).isEqualByComparingTo("379200");
        assertThat(b.getTotalEstimatedCost()).isEqualByComparingTo("379200");
        assertThat(s.bySection())
                .extracting("key", "amount")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                "Substructure", new BigDecimal("80000.00")),
                        org.assertj.core.groups.Tuple.tuple(
                                "Concrete work", new BigDecimal("36000.00")),
                        org.assertj.core.groups.Tuple.tuple(null, new BigDecimal("200000.00")));
        assertThat(s.byCost())
                .extracting("key", "amount")
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("MATERIAL", new BigDecimal("70000.00")),
                        org.assertj.core.groups.Tuple.tuple("LABOUR", new BigDecimal("5000.00")),
                        org.assertj.core.groups.Tuple.tuple(
                                "NOT_BROKEN_DOWN", new BigDecimal("241000.00")));
    }

    @Test
    void aPhaseOfAnotherProjectAPercentOver100AndABadCostPartAreRefused() {
        ConstructionProject other =
                projects.save(
                        ConstructionProject.builder()
                                .name("Elsewhere")
                                .realEstateCompanyId(developer.getId())
                                .status(ConstructionProject.ProjectStatus.PLANNING)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .currency(Currency.ETB)
                                .build());
        ConstructionPhase foreign =
                phases.save(
                        ConstructionPhase.builder()
                                .project(other)
                                .name("Theirs")
                                .status(ConstructionPhase.PhaseStatus.NOT_STARTED)
                                .type(ConstructionPhase.PhaseType.OTHER)
                                .sequence(1)
                                .build());
        assertThatThrownBy(() -> boqs.createBoQ(bill(line("A", "X", "1", "1", foreign.getId()))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("phase is not in this project");

        BillOfQuantitiesRequest tooMuch = bill(line("A", "X", "1", "1", null));
        tooMuch.setProfitPercent(new BigDecimal("150"));
        assertThatThrownBy(() -> boqs.createBoQ(tooMuch))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Profit must be between 0 and 100");

        BoQItemRequest bad = line("A", "X", "1", null, null);
        bad.setComponents(List.of(part(BoqRateComponent.Kind.MATERIAL, "Sand", "1", "-5")));
        assertThatThrownBy(() -> boqs.createBoQ(bill(bad)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("rate cannot be negative");
    }

    @Test
    void someoneElseApprovesThenTheBillIsLockedAndSetsThePhaseBudgets() {
        BillOfQuantitiesResponse b = boqs.createBoQ(sample());
        assertThat(b.getCanApprove()).isFalse();
        assertThatThrownBy(() -> boqs.approve(b.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Someone other than who prepared");

        UUID colleague = UUID.randomUUID();
        ConstructionTestAuth.signIn(colleague, developer.getId(), "realtor");
        assertThat(boqs.getBoQById(b.getId()).getCanApprove()).isTrue();
        BillOfQuantitiesResponse approved = boqs.approve(b.getId());

        assertThat(approved.getStatus().name()).isEqualTo("APPROVED");
        assertThat(approved.getApprovedBy()).isEqualTo(colleague);
        assertThat(approved.getApprovedAt()).isNotNull();
        assertThat(approved.getCanApprove()).isFalse();
        // Foundation: (75000 + 5000) x 1.20; structure: 36000 x 1.20. The provisional sum names no
        // phase.
        assertThat(phases.findById(foundation.getId()).orElseThrow().getBudget())
                .isEqualByComparingTo("96000");
        assertThat(phases.findById(structure.getId()).orElseThrow().getBudget())
                .isEqualByComparingTo("43200");

        assertThatThrownBy(() -> boqs.updateBoQ(b.getId(), sample()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("approved and can no longer be changed");
        assertThatThrownBy(() -> boqs.deleteBoQ(b.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("approved and can no longer be changed");
    }
}
