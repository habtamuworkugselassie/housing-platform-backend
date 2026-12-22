package com.housingplatform.market.service.impl;

import com.housingplatform.construction.domain.*;
import com.housingplatform.construction.repository.BillOfQuantitiesRepository;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.repository.MaterialInventoryRepository;
import com.housingplatform.construction.repository.MaterialOrderRepository;
import com.housingplatform.construction.repository.MaterialRepository;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.SampleDataSummary;
import com.housingplatform.market.dto.SampleDeveloperSummary;
import com.housingplatform.market.dto.SamplePreview;
import com.housingplatform.market.repository.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.MarketSampleDataService;
import com.housingplatform.market.service.MaterialOrderMirror;
import com.housingplatform.market.service.SiteStockService;
import com.housingplatform.market.service.TenderMatcher;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.purchase.dto.FeeQuote;
import com.housingplatform.purchase.service.PurchaseFeeSettings;
import com.housingplatform.shared.domain.Currency;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link MarketSampleDataService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class MarketSampleDataServiceImpl implements MarketSampleDataService {

    static final String REG_PREFIX = "SAMPLE-MKT-";

    static final String BUYER_EMAIL = "sample.buyer@ethiobuildconnect.et";

    static final String DEMO_MARK = "[sample] ";

    static final String DEVELOPER_NAME = "Dream Team Trading PLC";

    private static final String IMG = "/api/v1/market/samples/";

    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final MarketCategoryService categories;
    private final MarketListingRepository listings;
    private final MarketListingPriceHistoryRepository priceHistory;
    private final QuoteRequestRepository quoteRequests;
    private final ProductOrderRepository orders;
    private final TenderRepository tenders;
    private final TenderBidRepository bids;
    private final TenderInvitationRepository invitations;
    private final TenderQuestionRepository questions;
    private final TenderMatcher matcher;
    private final PurchaseFeeSettings fees;
    private final PasswordEncoder passwordEncoder;
    private final ConstructionProjectRepository projects;
    private final BillOfQuantitiesRepository boqs;
    private final SiteStockService siteStock;
    private final MaterialOrderMirror materialMirror;
    private final MaterialOrderRepository materialOrders;
    private final MaterialInventoryRepository inventories;
    private final MaterialRepository materials;

    @Override
    @Transactional(readOnly = true)
    public boolean present() {
        return organizations.findByRegistrationNumber(REG_PREFIX + "DERBA").isPresent();
    }

    @Override
    @Transactional
    public SampleDataSummary seed() {
        if (present())
            throw new BusinessException("Sample data is already present; remove it first");
        categories.seedIfMissing();

        Organization derba =
                org(
                        "DERBA",
                        "Derba Cement Distributors",
                        Organization.OrganizationType.SUPPLIER,
                        "Addis Ababa",
                        "Authorised distributor of Derba and Dangote cement with depots in Addis Ababa, Adama and Hawassa. Bulk delivery to site within 48 hours.");
        Organization habesha =
                org(
                        "HABESHA",
                        "Habesha Steel and Hardware",
                        Organization.OrganizationType.SUPPLIER,
                        "Addis Ababa",
                        "Reinforcement steel, hollow sections, roofing sheets and site hardware from Ethiopian mills and selected imports.");
        Organization finish =
                org(
                        "FINISH",
                        "Addis Finishing Supplies",
                        Organization.OrganizationType.SUPPLIER,
                        "Addis Ababa",
                        "Tiles, sanitary ware, paint and doors for apartment and villa finishing, with showroom in Bole.");
        Organization alpha =
                org(
                        "ALPHA",
                        "Alpha Builders",
                        Organization.OrganizationType.CONTRACTOR,
                        "Addis Ababa",
                        "Grade 1 general contractor: structural frames, mixed-use buildings and civil works across Addis Ababa and Oromia.");
        Organization beta =
                org(
                        "BETA",
                        "Beta Civil Works",
                        Organization.OrganizationType.CONTRACTOR,
                        "Adama",
                        "Grade 2 contractor for structural and MEP works, 14 completed residential projects.");
        Organization gamma =
                org(
                        "GAMMA",
                        "Gamma Finishing",
                        Organization.OrganizationType.FINISHING_CONTRACTOR,
                        "Addis Ababa",
                        "Tiling, gypsum, painting and aluminium works for developers and private clients.");
        Organization studio =
                org(
                        "STUDIO",
                        "Lalibela Design Studio",
                        Organization.OrganizationType.CONSULTANT_ARCHITECT,
                        "Addis Ababa",
                        "Architectural design, permit drawings and supervision for residential and commercial projects.");
        Optional<Organization> existingDev =
                dreamTeam()
                        .or(
                                () ->
                                        organizations.findAll().stream()
                                                .filter(
                                                        o ->
                                                                o.isSample()
                                                                        && o.getType()
                                                                                == Organization
                                                                                        .OrganizationType
                                                                                        .REAL_ESTATE_COMPANY
                                                                        && o.getStatus()
                                                                                == Organization
                                                                                        .OrganizationStatus
                                                                                        .APPROVED)
                                                .findFirst());
        Organization developer =
                existingDev.orElseGet(
                        () ->
                                org(
                                        "SUNRISE",
                                        "Sunrise Real Estate",
                                        Organization.OrganizationType.REAL_ESTATE_COMPANY,
                                        "Addis Ababa",
                                        "Developer of mid-rise apartment communities in Bole, CMC and Ayat."));
        int orgCount = existingDev.isPresent() ? 7 : 8;

        List<MarketListing> created = new ArrayList<>();
        // --- products
        created.add(
                product(
                        derba,
                        "materials-cement",
                        "Derba OPC 42.5N (50 kg bag)",
                        "Ordinary Portland cement for structural concrete. Ex-depot Addis Ababa; delivery priced per trip.",
                        "1150",
                        "bag",
                        true,
                        "5000",
                        10,
                        "Addis Ababa,Oromia,Amhara",
                        "Derba",
                        "cement",
                        Map.of(
                                "grade",
                                "42.5N",
                                "bagWeightKg",
                                "50",
                                "type",
                                "OPC",
                                "brand",
                                "Derba"),
                        List.of("1080", "1120")));
        created.add(
                product(
                        derba,
                        "materials-cement",
                        "Dangote PPC 32.5R (50 kg bag)",
                        "Pozzolana cement for masonry, plaster and non-structural work.",
                        "980",
                        "bag",
                        false,
                        "8000",
                        20,
                        "Addis Ababa,Oromia",
                        "Dangote",
                        "cement",
                        Map.of(
                                "grade",
                                "32.5R",
                                "bagWeightKg",
                                "50",
                                "type",
                                "PPC",
                                "brand",
                                "Dangote"),
                        List.of("940", "960")));
        created.add(
                product(
                        derba,
                        "materials-cement",
                        "Derba PLC 42.5R bulk (per ton)",
                        "Portland limestone cement delivered by bulk tanker to batching plants.",
                        "21500",
                        "ton",
                        true,
                        "400",
                        50,
                        "Addis Ababa,Oromia",
                        "Derba",
                        "cement",
                        Map.of(
                                "grade",
                                "42.5R",
                                "bagWeightKg",
                                "1000",
                                "type",
                                "PLC",
                                "brand",
                                "Derba"),
                        List.of("20800")));
        created.add(
                product(
                        habesha,
                        "materials-steel",
                        "Deformed rebar 12 mm B500 (per ton)",
                        "High-yield deformed reinforcement bar, 12 m lengths, mill certificates supplied.",
                        "96000",
                        "ton",
                        true,
                        "120",
                        5,
                        "Addis Ababa,Oromia,Amhara,Sidama",
                        "Steely RMI",
                        "steel",
                        Map.of(
                                "diameterMm",
                                "12",
                                "gradeSteel",
                                "B500",
                                "lengthM",
                                "12",
                                "finish",
                                "Deformed"),
                        List.of("92000", "94500")));
        created.add(
                product(
                        habesha,
                        "materials-steel",
                        "Deformed rebar 16 mm B500 (per ton)",
                        "High-yield deformed reinforcement bar, 12 m lengths.",
                        "95500",
                        "ton",
                        true,
                        "80",
                        5,
                        "Addis Ababa,Oromia",
                        "Steely RMI",
                        "steel",
                        Map.of(
                                "diameterMm",
                                "16",
                                "gradeSteel",
                                "B500",
                                "lengthM",
                                "12",
                                "finish",
                                "Deformed"),
                        List.of("93000")));
        created.add(
                product(
                        habesha,
                        "materials-roofing",
                        "EGA corrugated roofing sheet 0.35 mm, 3 m",
                        "Galvanised corrugated iron sheet, 0.35 mm gauge, 3 m length.",
                        "1850",
                        "piece",
                        true,
                        "600",
                        3,
                        "Addis Ababa,Oromia",
                        "EGA",
                        "roofing",
                        Map.of(
                                "roofType",
                                "Corrugated iron",
                                "gaugeMm",
                                "0.35",
                                "colour",
                                "Galvanised"),
                        List.of("1780")));
        created.add(
                product(
                        habesha,
                        "materials-aggregates",
                        "Crushed stone 02 (per m³)",
                        "Basalt aggregate, 20 mm nominal, washed. Delivered by 12 m³ tipper.",
                        "1650",
                        "m3",
                        true,
                        "2000",
                        2,
                        "Addis Ababa",
                        null,
                        "aggregates",
                        Map.of("aggType", "Crushed stone", "sizeMm", "20"),
                        List.of("1500", "1600")));
        created.add(
                product(
                        habesha,
                        "materials-aggregates",
                        "River sand (per m³)",
                        "Washed river sand for plaster and mortar, Awash source.",
                        "1400",
                        "m3",
                        true,
                        "3000",
                        2,
                        "Addis Ababa,Oromia",
                        null,
                        "aggregates",
                        Map.of("aggType", "Sand", "sizeMm", "2"),
                        List.of("1300")));
        created.add(
                product(
                        habesha,
                        "materials-blocks",
                        "Hollow concrete block 20 cm (per piece)",
                        "HCB 20x20x40 cm, 3.5 MPa, machine pressed.",
                        "32",
                        "piece",
                        true,
                        "20000",
                        3,
                        "Addis Ababa",
                        null,
                        "blocks",
                        Map.of(
                                "blockType",
                                "Hollow concrete block",
                                "dimensions",
                                "20x20x40 cm",
                                "strengthMpa",
                                "3.5"),
                        List.of("30")));
        created.add(
                product(
                        finish,
                        "materials-tiles",
                        "Porcelain floor tile 60x60 polished (per m²)",
                        "Polished porcelain, ivory, rectified edges. Boxes of 1.44 m².",
                        "1950",
                        "m2",
                        true,
                        "1200",
                        7,
                        "Addis Ababa,Oromia",
                        "Arerti",
                        "tiles",
                        Map.of("tileType", "Porcelain", "size", "60x60 cm", "use", "Floor"),
                        List.of("1850", "1900")));
        created.add(
                product(
                        finish,
                        "materials-tiles",
                        "Ceramic wall tile 30x60 (per m²)",
                        "Glazed ceramic wall tile for kitchens and bathrooms.",
                        "1150",
                        "m2",
                        true,
                        "900",
                        7,
                        "Addis Ababa",
                        "Arerti",
                        "tiles",
                        Map.of("tileType", "Ceramic", "size", "30x60 cm", "use", "Wall"),
                        List.of("1100")));
        created.add(
                product(
                        finish,
                        "materials-paint",
                        "Emulsion interior paint 20 litre",
                        "Washable matt emulsion for interior walls, white and tinted.",
                        "7800",
                        "piece",
                        true,
                        "300",
                        3,
                        "Addis Ababa,Oromia,Amhara",
                        "Nifas Silk",
                        "paint",
                        Map.of("paintType", "Emulsion", "packLitre", "20", "brand", "Nifas Silk"),
                        List.of("7400")));
        created.add(
                product(
                        finish,
                        "materials-plumbing",
                        "PPR pipe 25 mm PN20 (4 m length)",
                        "Hot and cold water PPR pipe with fittings available.",
                        "620",
                        "piece",
                        true,
                        "1500",
                        3,
                        "Addis Ababa",
                        "Kaleb",
                        "plumbing",
                        Map.of("plumbType", "Pipe", "size", "25 mm", "brand", "Kaleb"),
                        List.of("590")));
        created.add(
                product(
                        finish,
                        "materials-electrical",
                        "Copper cable 2.5 mm² (100 m roll)",
                        "PVC insulated single-core copper cable, 100 m roll.",
                        "9200",
                        "piece",
                        true,
                        "400",
                        3,
                        "Addis Ababa,Oromia",
                        "Ethio Cable",
                        "electrical",
                        Map.of("elecType", "Cable", "rating", "2.5 mm²", "brand", "Ethio Cable"),
                        List.of("8800")));
        created.add(
                product(
                        finish,
                        "materials-doors-windows",
                        "Solid wood flush door 90x210 cm",
                        "Teak veneer flush door with frame and architrave, unpainted.",
                        "14500",
                        "piece",
                        true,
                        "60",
                        14,
                        "Addis Ababa",
                        null,
                        "doors",
                        Map.of("material", "Wood", "dimensions", "90x210 cm", "glazed", "false"),
                        List.of("13800")));
        created.add(
                product(
                        habesha,
                        "equipment-hire",
                        "Concrete mixer 500 L with operator (per day)",
                        "Diesel concrete mixer with operator and fuel, delivered to site in Addis Ababa.",
                        "4500",
                        "day",
                        true,
                        null,
                        1,
                        "Addis Ababa",
                        null,
                        "equipment",
                        Map.of("equipType", "Concrete mixer", "withOperator", "true"),
                        List.of()));
        // --- services
        created.add(
                service(
                        alpha,
                        "services-structural",
                        "Structural frame construction (RC)",
                        "Reinforced-concrete frames for G+4 to G+12 buildings, including formwork, rebar and concrete. Price per m² of built area, excluding materials.",
                        "4800",
                        "6500",
                        "m2",
                        "Addis Ababa, Oromia",
                        Map.of("yearsExperience", "15"),
                        "structural"));
        created.add(
                service(
                        alpha,
                        "services-general-contracting",
                        "General contracting for residential buildings",
                        "Turnkey construction of apartment blocks and villas; Grade 1 licence.",
                        null,
                        null,
                        "project",
                        "Addis Ababa, Oromia, Amhara",
                        Map.of(
                                "gradeLicence",
                                "Grade 1",
                                "yearsExperience",
                                "15",
                                "regions",
                                "Addis Ababa, Oromia, Amhara"),
                        "structural"));
        created.add(
                service(
                        beta,
                        "services-structural",
                        "Structural and civil works",
                        "Foundations, retaining walls and RC frames up to G+7. Grade 2.",
                        "4200",
                        "5800",
                        "m2",
                        "Adama, Addis Ababa",
                        Map.of("yearsExperience", "9"),
                        "structural"));
        created.add(
                service(
                        beta,
                        "services-mep",
                        "Electrical and plumbing installation",
                        "Complete MEP for apartment buildings, from first fix to commissioning.",
                        "1800",
                        "2600",
                        "m2",
                        "Addis Ababa, Adama",
                        Map.of(),
                        "mep"));
        created.add(
                service(
                        gamma,
                        "services-finishing",
                        "Tiling and gypsum finishing",
                        "Floor and wall tiling, gypsum ceilings and painting. Labour only or with materials.",
                        "650",
                        "1100",
                        "m2",
                        "Addis Ababa",
                        Map.of(),
                        "finishing"));
        created.add(
                service(
                        studio,
                        "services-architectural-design",
                        "Architectural design and permit drawings",
                        "Concept to permit set for residential and mixed-use projects; 3D visualisation included.",
                        null,
                        null,
                        "project",
                        "Ethiopia",
                        Map.of(),
                        "architecture"));
        listings.saveAll(created);
        for (MarketListing l : created) history(l);

        // --- buyer with a quote request and orders
        User buyer =
                users.findByEmail(BUYER_EMAIL)
                        .orElseGet(
                                () ->
                                        users.save(
                                                User.builder()
                                                        .email(BUYER_EMAIL)
                                                        .passwordHash(
                                                                passwordEncoder.encode(
                                                                        UUID.randomUUID()
                                                                                .toString()))
                                                        .firstName("Sample")
                                                        .lastName("Buyer")
                                                        .phoneNumber("+251900000000")
                                                        .status(User.UserStatus.ACTIVE)
                                                        .emailVerified(true)
                                                        .roles(
                                                                new HashSet<>(
                                                                        Set.of(
                                                                                User.UserRole
                                                                                        .BUYER)))
                                                        .build()));
        MarketListing cement = created.get(0);
        QuoteRequest q =
                quoteRequests.save(
                        QuoteRequest.builder()
                                .listing(cement)
                                .seller(derba)
                                .buyerUserId(buyer.getId())
                                .quantity(new BigDecimal("400"))
                                .unit("bag")
                                .message(
                                        "Need delivery to a site in Ayat; can you include transport?")
                                .deliveryRegion("Addis Ababa")
                                .neededBy(LocalDate.now().plusDays(10))
                                .status(QuoteRequest.Status.QUOTED)
                                .expiresAt(LocalDateTime.now().plusDays(14))
                                .build());
        q.getQuotes()
                .add(
                        Quote.builder()
                                .request(q)
                                .unitPrice(new BigDecimal("1120"))
                                .quantity(new BigDecimal("400"))
                                .currency("ETB")
                                .vatInclusive(true)
                                .leadTimeDays(2)
                                .validUntil(LocalDate.now().plusDays(7))
                                .notes("Includes delivery to Ayat by 12-ton truck.")
                                .build());
        quoteRequests.save(q);
        ProductOrder paid =
                order(
                        buyer,
                        derba,
                        created.get(1),
                        "60",
                        ProductOrder.PaymentMethod.BANK_TRANSFER,
                        ProductOrder.Status.DISPATCHED,
                        ProductOrder.PaymentStatus.PAID);
        ProductOrder placed =
                order(
                        buyer,
                        finish,
                        created.get(9),
                        "85",
                        ProductOrder.PaymentMethod.ONLINE,
                        ProductOrder.Status.PLACED,
                        ProductOrder.PaymentStatus.NONE);
        orders.saveAll(List.of(paid, placed));

        // --- tenders
        MarketCategory structural = categories.loadBySlug("services-structural");
        Tender open =
                tenders.save(
                        tender(
                                developer,
                                structural,
                                "Structural frame for Ayat Phase 3, Block C (G+7)",
                                "Reinforced-concrete frame for a G+7 apartment block of 48 units: foundations (piles already in place), columns, beams, slabs and stair cores. Contractor supplies formwork, rebar and concrete; client supplies drawings and BoQ. 14-month programme.",
                                "Ayat, Addis Ababa",
                                new BigDecimal("42000000"),
                                new BigDecimal("58000000"),
                                true,
                                LocalDateTime.now().plusDays(21),
                                Tender.Status.OPEN));
        TenderService.record(open, Tender.Status.OPEN, "Published (sample)");
        matcher.inviteEligible(open);
        questions.save(
                TenderQuestion.builder()
                        .tender(open)
                        .organization(beta)
                        .question("Is the tower crane supplied by the client or the contractor?")
                        .answer("The contractor supplies all plant, including the crane.")
                        .answeredAt(LocalDateTime.now().minusDays(1))
                        .published(true)
                        .build());
        TenderBid sealed = bids.save(bid(open, beta, "49800000", 400, TenderBid.Status.SUBMITTED));
        Tender awarded =
                tender(
                        developer,
                        categories.loadBySlug("services-finishing"),
                        "Finishing works, CMC Residences Block A",
                        "Floor and wall tiling, gypsum ceilings, painting and aluminium windows for 36 apartments. Materials by the client except paint.",
                        "CMC, Addis Ababa",
                        new BigDecimal("9000000"),
                        new BigDecimal("12000000"),
                        false,
                        LocalDateTime.now().minusDays(20),
                        Tender.Status.AWARDED);
        awarded.setOpenedAt(LocalDateTime.now().minusDays(19));
        awarded.setAwardedAt(LocalDateTime.now().minusDays(12));
        awarded.setAwardReason("Best combination of price, references and a 150-day programme.");
        awarded = tenders.save(awarded);
        TenderService.record(awarded, Tender.Status.OPEN, "Published (sample)");
        TenderService.record(awarded, Tender.Status.CLOSED, "Submission deadline reached");
        TenderService.record(awarded, Tender.Status.UNDER_EVALUATION, "Bids opened");
        TenderService.record(awarded, Tender.Status.AWARDED, "Awarded to Gamma Finishing");
        TenderBid win = bid(awarded, gamma, "10400000", 150, TenderBid.Status.AWARDED);
        win.setScorePrice(new BigDecimal("100.00"));
        win.setScoreTotal(new BigDecimal("100.00"));
        TenderBid lose = bid(awarded, alpha, "11900000", 180, TenderBid.Status.REJECTED);
        lose.setScorePrice(new BigDecimal("87.39"));
        lose.setScoreTotal(new BigDecimal("87.39"));
        bids.saveAll(List.of(win, lose));
        awarded.setAwardedBidId(win.getId());
        tenders.save(awarded);
        invitations.saveAll(
                List.of(
                        TenderInvitation.builder()
                                .tender(awarded)
                                .organization(gamma)
                                .source(TenderInvitation.Source.AUTO_MATCH)
                                .notifiedAt(awarded.getPublishedAt())
                                .viewedAt(awarded.getPublishedAt().plusHours(5))
                                .build(),
                        TenderInvitation.builder()
                                .tender(awarded)
                                .organization(alpha)
                                .source(TenderInvitation.Source.MANUAL)
                                .notifiedAt(awarded.getPublishedAt())
                                .viewedAt(awarded.getPublishedAt().plusDays(1))
                                .build()));

        if (dreamTeam().isPresent())
            developerDemo(
                    developer,
                    buyer,
                    title ->
                            created.stream()
                                    .filter(l -> l.getTitle().startsWith(title))
                                    .findFirst()
                                    .orElseThrow());
        log.info(
                "Marketplace sample data seeded: {} organizations, {} listings",
                orgCount,
                created.size());
        return new SampleDataSummary(orgCount, created.size(), 1, 2, 2, 3);
    }

    private Optional<Organization> dreamTeam() {
        return organizations.findByNameIgnoreCase(DEVELOPER_NAME).stream()
                .filter(o -> o.getStatus() == Organization.OrganizationStatus.APPROVED)
                .findFirst();
    }

    /**
     * Adds construction projects, bills of quantities, supplier orders and a tender to Dream Team
     * Trading PLC.
     */
    @Override
    @Transactional
    public SampleDeveloperSummary seedDeveloper() {
        if (!present()) throw new BusinessException("Add the marketplace sample data first");
        Organization dev =
                dreamTeam()
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                DEVELOPER_NAME
                                                        + " is not an approved organization"));
        if (developerDemoPresent(dev))
            throw new BusinessException(
                    "The developer sample data is already present; remove it first");
        User buyer = users.findByEmail(BUYER_EMAIL).orElseThrow();
        Map<String, MarketListing> byTitle = new HashMap<>();
        for (Organization o : organizations.findAll()) {
            if (o.getRegistrationNumber() != null
                    && o.getRegistrationNumber().startsWith(REG_PREFIX))
                listings.findByOrganizationIdOrderByUpdatedAtDesc(o.getId())
                        .forEach(l -> byTitle.put(l.getTitle(), l));
        }
        return developerDemo(
                dev,
                buyer,
                title ->
                        byTitle.entrySet().stream()
                                .filter(e -> e.getKey().startsWith(title))
                                .map(Map.Entry::getValue)
                                .findFirst()
                                .orElseThrow());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean developerDemoPresent() {
        return dreamTeam().map(this::developerDemoPresent).orElse(false);
    }

    private boolean developerDemoPresent(Organization dev) {
        return projects.findAll().stream()
                .anyMatch(
                        p ->
                                dev.getId().equals(p.getRealEstateCompanyId())
                                        && p.getDescription() != null
                                        && p.getDescription().startsWith(DEMO_MARK));
    }

    private SampleDeveloperSummary developerDemo(
            Organization dev, User buyer, java.util.function.Function<String, MarketListing> find) {
        ConstructionProject ayat =
                projects.save(
                        ConstructionProject.builder()
                                .name("Ayat Phase 3, Block C (G+7)")
                                .description(
                                        DEMO_MARK
                                                + "48-unit apartment block, reinforced-concrete frame.")
                                .realEstateCompanyId(dev.getId())
                                .status(ConstructionProject.ProjectStatus.IN_PROGRESS)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .startDate(LocalDate.now().minusDays(120))
                                .plannedEndDate(LocalDate.now().plusDays(300))
                                .budget(new BigDecimal("52000000"))
                                .totalCost(new BigDecimal("14800000"))
                                .currency(Currency.ETB)
                                .locationAddress("Plot 14, Block C, Ayat")
                                .locationCity("Addis Ababa")
                                .locationCountry("Ethiopia")
                                .build());
        ConstructionProject cmc =
                projects.save(
                        ConstructionProject.builder()
                                .name("CMC Residences, Block A")
                                .description(DEMO_MARK + "36 apartments, finishing and fit-out.")
                                .realEstateCompanyId(dev.getId())
                                .status(ConstructionProject.ProjectStatus.PLANNING)
                                .type(ConstructionProject.ProjectType.NEW_CONSTRUCTION)
                                .startDate(LocalDate.now().plusDays(30))
                                .plannedEndDate(LocalDate.now().plusDays(330))
                                .budget(new BigDecimal("18000000"))
                                .totalCost(BigDecimal.ZERO)
                                .currency(Currency.ETB)
                                .locationAddress("CMC, near the roundabout")
                                .locationCity("Addis Ababa")
                                .locationCountry("Ethiopia")
                                .build());
        ayat.getPhases()
                .add(
                        phase(
                                ayat,
                                "Foundation and piling",
                                ConstructionPhase.PhaseType.FOUNDATION,
                                ConstructionPhase.PhaseStatus.COMPLETED,
                                100,
                                1,
                                "9000000",
                                "8700000"));
        ayat.getPhases()
                .add(
                        phase(
                                ayat,
                                "Structural frame",
                                ConstructionPhase.PhaseType.FRAMING,
                                ConstructionPhase.PhaseStatus.IN_PROGRESS,
                                45,
                                2,
                                "26000000",
                                "6100000"));
        ayat.getPhases()
                .add(
                        phase(
                                ayat,
                                "Finishing",
                                ConstructionPhase.PhaseType.FINISHING,
                                ConstructionPhase.PhaseStatus.NOT_STARTED,
                                0,
                                3,
                                "17000000",
                                "0"));
        projects.save(ayat);

        MarketListing cement = find.apply("Derba OPC 42.5N");
        MarketListing stone = find.apply("Crushed stone 02");
        MarketListing sand = find.apply("River sand");
        MarketListing blocks = find.apply("Hollow concrete block");
        MarketListing tiles = find.apply("Porcelain floor tile");
        MarketListing paint = find.apply("Emulsion interior paint");
        BillOfQuantities structure =
                boq(
                        ayat,
                        "Block C structure and masonry",
                        cement,
                        "400",
                        stone,
                        "120",
                        sand,
                        "80",
                        blocks,
                        "6000");
        BillOfQuantities finishing =
                boq(
                        cmc,
                        "Block A finishing materials",
                        tiles,
                        "900",
                        paint,
                        "120",
                        null,
                        null,
                        null,
                        null);

        List<ProductOrder> placed = new ArrayList<>();
        placed.add(
                projectOrder(
                        buyer,
                        dev,
                        ayat,
                        structure,
                        cement,
                        "150",
                        ProductOrder.PaymentMethod.BANK_TRANSFER,
                        ProductOrder.Status.DISPATCHED,
                        "SAMPLE-P1"));
        ProductOrder done =
                projectOrder(
                        buyer,
                        dev,
                        ayat,
                        structure,
                        stone,
                        "60",
                        ProductOrder.PaymentMethod.ON_DELIVERY,
                        ProductOrder.Status.DELIVERED,
                        "SAMPLE-P2");
        placed.add(done);
        placed.add(
                projectOrder(
                        buyer,
                        dev,
                        ayat,
                        structure,
                        blocks,
                        "2500",
                        ProductOrder.PaymentMethod.ONLINE,
                        ProductOrder.Status.PLACED,
                        "SAMPLE-P3"));
        orders.saveAll(placed);
        placed.forEach(materialMirror::sync);
        siteStock.receive(done);

        MarketCategory design = categories.loadBySlug("services-finishing");
        Tender t =
                tender(
                        dev,
                        design,
                        "Aluminium windows and doors, CMC Residences Block A",
                        "Supply and installation of aluminium windows and doors for 36 apartments, with samples approved before production.",
                        "CMC, Addis Ababa",
                        new BigDecimal("3500000"),
                        new BigDecimal("5200000"),
                        true,
                        LocalDateTime.now().plusDays(14),
                        Tender.Status.OPEN);
        t.setReference("TND-" + java.time.Year.now().getValue() + "-SMP03");
        tenders.save(t);
        TenderService.record(t, Tender.Status.OPEN, "Published (sample)");
        // Invited like the first sample tender; a sample tender sends no email.
        matcher.inviteEligible(t);
        return new SampleDeveloperSummary(2, 2, placed.size(), 1);
    }

    private static ConstructionPhase phase(
            ConstructionProject p,
            String name,
            ConstructionPhase.PhaseType type,
            ConstructionPhase.PhaseStatus status,
            int pct,
            int seq,
            String budget,
            String cost) {
        return ConstructionPhase.builder()
                .project(p)
                .name(name)
                .type(type)
                .status(status)
                .completionPercentage(pct)
                .sequence(seq)
                .budget(new BigDecimal(budget))
                .actualCost(new BigDecimal(cost))
                .startDate(LocalDate.now().minusDays(120L - seq * 30L))
                .plannedEndDate(LocalDate.now().plusDays(seq * 90L))
                .build();
    }

    private BillOfQuantities boq(ConstructionProject p, String name, Object... pairs) {
        BillOfQuantities b =
                BillOfQuantities.builder()
                        .project(p)
                        .name(name)
                        .description(DEMO_MARK + "Priced from the marketplace catalogue.")
                        .status(BillOfQuantities.BoQStatus.APPROVED)
                        .build();
        BigDecimal total = BigDecimal.ZERO;
        int seq = 1;
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i] == null) continue;
            MarketListing l = (MarketListing) pairs[i];
            BigDecimal qty = new BigDecimal((String) pairs[i + 1]);
            BigDecimal price = MarketListingService.normalisedPrice(l);
            BigDecimal line = qty.multiply(price);
            b.getItems()
                    .add(
                            BoQItem.builder()
                                    .billOfQuantities(b)
                                    .itemName(l.getTitle())
                                    .unit(l.getUnit())
                                    .quantity(qty)
                                    .unitPrice(price)
                                    .totalPrice(line)
                                    .listingId(l.getId())
                                    .categoryId(l.getCategory().getId())
                                    .sequence(seq++)
                                    .build());
            total = total.add(line);
        }
        b.setTotalEstimatedCost(total);
        return boqs.save(b);
    }

    private ProductOrder projectOrder(
            User buyer,
            Organization dev,
            ConstructionProject p,
            BillOfQuantities b,
            MarketListing l,
            String qty,
            ProductOrder.PaymentMethod method,
            ProductOrder.Status status,
            String code) {
        boolean live = status != ProductOrder.Status.PLACED;
        ProductOrder o =
                order(
                        buyer,
                        l.getOrganization(),
                        l,
                        qty,
                        method,
                        live ? ProductOrder.Status.DISPATCHED : status,
                        live ? ProductOrder.PaymentStatus.PAID : ProductOrder.PaymentStatus.NONE);
        o.setOrderNumber("PO-" + java.time.Year.now().getValue() + "-" + code);
        o.setBuyerOrgId(dev.getId());
        o.setProjectId(p.getId());
        o.setBoqId(b.getId());
        o.setDeliveryAddress(p.getLocationAddress() + ", " + p.getLocationCity());
        BoQItem line =
                b.getItems().stream()
                        .filter(i -> l.getId().equals(i.getListingId()))
                        .findFirst()
                        .orElseThrow();
        o.getItems().get(0).setBoqItemId(line.getId());
        if (status == ProductOrder.Status.DELIVERED) {
            o.setStatus(ProductOrder.Status.DELIVERED);
            o.setDeliveredAt(LocalDateTime.now().minusDays(2));
            o.getHistory()
                    .add(
                            ProductOrderHistory.builder()
                                    .order(o)
                                    .status(ProductOrder.Status.DELIVERED)
                                    .note("Received on site")
                                    .createdAt(LocalDateTime.now().minusDays(2))
                                    .build());
        }
        return o;
    }

    /**
     * The sample organizations and tenders to delete, and what is kept because customers used it.
     */
    private record Plan(
            List<Organization> remove, Set<UUID> keepTenders, List<SamplePreview.Kept> kept) {}

    private boolean isSampleOrg(Organization o) {
        return o != null
                && o.getRegistrationNumber() != null
                && o.getRegistrationNumber().startsWith(REG_PREFIX);
    }

    private Plan plan() {
        UUID sampleBuyer = users.findByEmail(BUYER_EMAIL).map(User::getId).orElse(null);
        List<Organization> all =
                organizations.findAll().stream().filter(this::isSampleOrg).toList();
        List<Organization> remove = new ArrayList<>();
        List<SamplePreview.Kept> kept = new ArrayList<>();
        Set<UUID> keepTenders = new HashSet<>();
        for (Organization o : all) {
            long realOrders =
                    orders.findBySellerIdOrderByCreatedAtDesc(o.getId()).stream()
                            .filter(
                                    x ->
                                            x.getProjectId() == null
                                                    && !Objects.equals(
                                                            x.getBuyerUserId(), sampleBuyer))
                            .count();
            long realQuotes =
                    quoteRequests.findBySellerIdOrderByCreatedAtDesc(o.getId()).stream()
                            .filter(q -> !Objects.equals(q.getBuyerUserId(), sampleBuyer))
                            .count();
            if (realOrders + realQuotes > 0) {
                kept.add(
                        new SamplePreview.Kept(
                                "organization",
                                o.getName(),
                                realOrders
                                        + " order(s) and "
                                        + realQuotes
                                        + " quote request(s) submitted by real customers"));
            } else {
                remove.add(o);
            }
        }
        for (Tender t : tenders.findAll()) {
            boolean sampleDev = isSampleOrg(t.getDeveloper());
            boolean sampleNote =
                    t.getHistory().stream().anyMatch(h -> "Published (sample)".equals(h.getNote()));
            if (!sampleDev && !sampleNote) continue;
            long realBids =
                    bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).stream()
                            .filter(b -> !isSampleOrg(b.getBidder()))
                            .count();
            if (realBids > 0) {
                keepTenders.add(t.getId());
                kept.add(
                        new SamplePreview.Kept(
                                "tender",
                                t.getTitle(),
                                realBids + " bid(s) submitted by real companies"));
            }
        }
        // A tender that stays needs the sample developer that posted it.
        for (Tender t : tenders.findAll()) {
            if (keepTenders.contains(t.getId())
                    && remove.removeIf(o -> o.getId().equals(t.getDeveloper().getId()))) {
                kept.add(
                        new SamplePreview.Kept(
                                "organization",
                                t.getDeveloper().getName(),
                                "posted a tender that real companies have bid on"));
            }
        }
        return new Plan(remove, keepTenders, kept);
    }

    @Override
    @Transactional(readOnly = true)
    public SamplePreview preview() {
        Plan plan = plan();
        int lst = 0, tnd = 0, bd = 0, qr = 0, od = 0;
        for (Organization o : plan.remove()) {
            lst += listings.findByOrganizationIdOrderByUpdatedAtDesc(o.getId()).size();
            qr += quoteRequests.findBySellerIdOrderByCreatedAtDesc(o.getId()).size();
            od += orders.findBySellerIdOrderByCreatedAtDesc(o.getId()).size();
        }
        for (Tender t : tenders.findAll()) {
            boolean sampleDev = isSampleOrg(t.getDeveloper());
            boolean sampleNote =
                    t.getHistory().stream().anyMatch(h -> "Published (sample)".equals(h.getNote()));
            if ((!sampleDev && !sampleNote) || plan.keepTenders().contains(t.getId())) continue;
            tnd++;
            bd += bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).size();
        }
        return new SamplePreview(
                new SampleDataSummary(plan.remove().size(), lst, qr, od, tnd, bd), plan.kept());
    }

    @Override
    @Transactional
    public SampleDataSummary remove() {
        Plan plan = plan();
        List<Organization> sample = plan.remove();
        int lst = 0, tnd = 0, bd = 0, qr = 0, od = 0;
        // Developer demo: product orders tied to sample projects, then their bills and projects.
        for (ConstructionProject p : projects.findAll()) {
            if (p.getDescription() == null || !p.getDescription().startsWith(DEMO_MARK)) continue;
            materialOrders.deleteAll(
                    materialOrders
                            .findByProjectId(
                                    p.getId(), org.springframework.data.domain.Pageable.unpaged())
                            .getContent());
            orders.deleteAll(orders.findByProjectIdOrderByCreatedAtDesc(p.getId()));
            orders.flush();
            inventories.deleteAll(inventories.findByProjectId(p.getId()));
            boqs.deleteAll(boqs.findByProjectId(p.getId()));
            projects.delete(p);
        }
        // Tenders first (bids, questions and invitations hang off them), including those posted by
        // a
        // pre-existing sample developer.
        for (Tender t : tenders.findAll()) {
            boolean sampleDev = isSampleOrg(t.getDeveloper());
            boolean sampleNote =
                    t.getHistory().stream().anyMatch(h -> "Published (sample)".equals(h.getNote()));
            if ((!sampleDev && !sampleNote) || plan.keepTenders().contains(t.getId())) continue;
            bd += bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).size();
            bids.deleteAll(bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()));
            questions.deleteAll(questions.findByTenderIdOrderByAskedAtAsc(t.getId()));
            invitations.deleteAll(invitations.findByTenderIdOrderByCreatedAtAsc(t.getId()));
            tenders.delete(t);
            tnd++;
        }
        for (Organization o : sample) {
            bids.deleteAll(bids.findByBidderIdOrderByUpdatedAtDesc(o.getId()));
            invitations.deleteAll(invitations.findByOrganizationIdOrderByCreatedAtDesc(o.getId()));
            List<QuoteRequest> qs = quoteRequests.findBySellerIdOrderByCreatedAtDesc(o.getId());
            qr += qs.size();
            quoteRequests.deleteAll(qs);
            List<ProductOrder> os = orders.findBySellerIdOrderByCreatedAtDesc(o.getId());
            od += os.size();
            orders.deleteAll(os);
        }
        users.findByEmail(BUYER_EMAIL)
                .ifPresent(
                        u -> {
                            orders.deleteAll(
                                    orders.findByBuyerUserIdOrderByCreatedAtDesc(u.getId()));
                            quoteRequests.deleteAll(
                                    quoteRequests.findByBuyerUserIdOrderByCreatedAtDesc(u.getId()));
                            users.delete(u);
                        });
        orders.flush();
        for (Organization o : sample) materials.deleteAll(materials.findBySupplierId(o.getId()));
        for (Organization o : sample) {
            List<MarketListing> ls = listings.findByOrganizationIdOrderByUpdatedAtDesc(o.getId());
            lst += ls.size();
            ls.forEach(l -> priceHistory.deleteByListingId(l.getId()));
            listings.deleteAll(ls);
        }
        listings.flush();
        organizations.deleteAll(sample);
        return new SampleDataSummary(sample.size(), lst, qr, od, tnd, bd);
    }

    // ------------------------------------------------------------------ builders

    private Organization org(
            String code,
            String name,
            Organization.OrganizationType type,
            String city,
            String description) {
        Organization o =
                Organization.builder()
                        .name(name)
                        .registrationNumber(REG_PREFIX + code)
                        .type(type)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .sample(true)
                        .businessRegistration("sample")
                        .license("sample")
                        .vatRegistration("sample")
                        .tinRegistration("sample")
                        .businessRegistrationNumber("BR-" + code)
                        .licenseNumber("LIC-" + code)
                        .vatNumber("VAT-" + code)
                        .tinNumber("TIN-" + code)
                        .city(city)
                        .country("Ethiopia")
                        .address(city + ", Ethiopia")
                        .description(description)
                        .build();
        OrganizationContact c =
                OrganizationContact.builder()
                        .organization(o)
                        .email(code.toLowerCase(Locale.ROOT) + "@sample.ethiobuildconnect.et")
                        .build();
        o.setContact(c);
        return organizations.save(o);
    }

    private MarketListing product(
            Organization org,
            String cat,
            String title,
            String desc,
            String price,
            String unit,
            boolean vatIncl,
            String stock,
            int lead,
            String areas,
            String brand,
            String img,
            Map<String, String> attrs,
            List<String> oldPrices) {
        MarketCategory c = categories.loadBySlug(cat);
        MarketListing l =
                MarketListing.builder()
                        .organization(org)
                        .category(c)
                        .kind(MarketCategory.Kind.PRODUCT)
                        .title(title)
                        .slug(slug(title, org))
                        .descriptionEn(desc)
                        .priceModel(MarketListing.PriceModel.PER_UNIT)
                        .unitPrice(new BigDecimal(price))
                        .currency("ETB")
                        .unit(unit)
                        .vatInclusive(vatIncl)
                        .stockQty(stock == null ? null : new BigDecimal(stock))
                        .leadTimeDays(lead)
                        .deliveryAreas(areas)
                        .brand(brand)
                        .status(MarketListing.Status.PUBLISHED)
                        .featured(oldPrices.size() > 1)
                        .publishedAt(LocalDateTime.now().minusDays(oldPrices.size() * 7L + 3))
                        .viewCount(40 + title.length() * 3L)
                        .build();
        attrs.forEach((k, v) -> l.getAttributes().add(attr(l, k, v)));
        l.getImages()
                .add(
                        MediaAttachment.builder()
                                .listing(l)
                                .imageUrl(IMG + img)
                                .contentType("image/svg+xml")
                                .fileName(img + ".svg")
                                .displayOrder(0)
                                .isPrimary(true)
                                .mediaKind(MediaAttachment.MediaKind.IMAGE)
                                .build());
        pending.put(l, oldPrices);
        return l;
    }

    private MarketListing service(
            Organization org,
            String cat,
            String title,
            String desc,
            String from,
            String to,
            String unit,
            String area,
            Map<String, String> attrs,
            String img) {
        MarketCategory c = categories.loadBySlug(cat);
        boolean range = from != null;
        MarketListing l =
                MarketListing.builder()
                        .organization(org)
                        .category(c)
                        .kind(MarketCategory.Kind.SERVICE)
                        .title(title)
                        .slug(slug(title, org))
                        .descriptionEn(desc)
                        .priceModel(
                                range
                                        ? MarketListing.PriceModel.RANGE
                                        : MarketListing.PriceModel.ON_REQUEST)
                        .priceFrom(range ? new BigDecimal(from) : null)
                        .priceTo(range ? new BigDecimal(to) : null)
                        .currency("ETB")
                        .unit(unit)
                        .vatInclusive(true)
                        .serviceArea(area)
                        .status(MarketListing.Status.PUBLISHED)
                        .publishedAt(LocalDateTime.now().minusDays(9))
                        .viewCount(25 + title.length() * 2L)
                        .build();
        attrs.forEach((k, v) -> l.getAttributes().add(attr(l, k, v)));
        l.getImages()
                .add(
                        MediaAttachment.builder()
                                .listing(l)
                                .imageUrl(IMG + img)
                                .contentType("image/svg+xml")
                                .fileName(img + ".svg")
                                .displayOrder(0)
                                .isPrimary(true)
                                .mediaKind(MediaAttachment.MediaKind.IMAGE)
                                .build());
        pending.put(l, List.of());
        return l;
    }

    private final Map<MarketListing, List<String>> pending = new IdentityHashMap<>();

    private void history(MarketListing l) {
        List<String> old = pending.getOrDefault(l, List.of());
        int n = old.size();
        for (int i = 0; i < n; i++) {
            priceHistory.save(
                    MarketListingPriceHistory.builder()
                            .listing(l)
                            .unitPrice(new BigDecimal(old.get(i)))
                            .currency("ETB")
                            .recordedAt(LocalDateTime.now().minusDays((n - i) * 30L + 2))
                            .build());
        }
        priceHistory.save(
                MarketListingPriceHistory.builder()
                        .listing(l)
                        .unitPrice(l.getUnitPrice())
                        .priceFrom(l.getPriceFrom())
                        .priceTo(l.getPriceTo())
                        .currency("ETB")
                        .recordedAt(LocalDateTime.now().minusDays(2))
                        .build());
        pending.remove(l);
    }

    private static MarketListingAttribute attr(MarketListing l, String key, String value) {
        BigDecimal num = null;
        try {
            num = new BigDecimal(value);
        } catch (NumberFormatException ignored) {
            // text value
        }
        return MarketListingAttribute.builder()
                .listing(l)
                .attrKey(key)
                .valueText(value)
                .valueNumber(num)
                .build();
    }

    private String slug(String title, Organization org) {
        String base =
                title.toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-")
                        .replaceAll("(^-|-$)", "");
        if (base.length() > 80) base = base.substring(0, 80);
        String s =
                base
                        + "-"
                        + org.getRegistrationNumber()
                                .substring(REG_PREFIX.length())
                                .toLowerCase(Locale.ROOT);
        int i = 2;
        String candidate = s;
        while (listings.existsBySlug(candidate)) candidate = s + "-" + (i++);
        return candidate;
    }

    private ProductOrder order(
            User buyer,
            Organization seller,
            MarketListing l,
            String qty,
            ProductOrder.PaymentMethod method,
            ProductOrder.Status status,
            ProductOrder.PaymentStatus pay) {
        BigDecimal q = new BigDecimal(qty);
        BigDecimal line = l.getUnitPrice().multiply(q);
        if (!l.isVatInclusive()) line = line.multiply(new BigDecimal("1.15"));
        line = line.setScale(2, RoundingMode.HALF_UP);
        FeeQuote fee = fees.quote(line);
        ProductOrder o =
                ProductOrder.builder()
                        .orderNumber(
                                "PO-"
                                        + java.time.Year.now().getValue()
                                        + "-SAMPLE"
                                        + (status == ProductOrder.Status.PLACED ? "02" : "01"))
                        .seller(seller)
                        .buyerUserId(buyer.getId())
                        .status(status)
                        .paymentMethod(method)
                        .paymentStatus(pay)
                        .currency("ETB")
                        .subtotal(line)
                        .vatAmount(
                                l.isVatInclusive()
                                        ? BigDecimal.ZERO
                                        : line.subtract(
                                                line.divide(
                                                        new BigDecimal("1.15"),
                                                        2,
                                                        RoundingMode.HALF_UP)))
                        .feeMarkupPercent(fee.markupPercent())
                        .feeMarkupAmount(fee.markupAmount())
                        .feeVatRate(fee.vatRate())
                        .feeVatAmount(fee.vatAmount())
                        .total(line.add(fee.total()))
                        .deliveryAddress("Site office, Ayat Phase 3")
                        .deliveryRegion("Addis Ababa")
                        .contactPhone("+251900000000")
                        .contactEmail(BUYER_EMAIL)
                        .notes("Please call the site engineer before delivery.")
                        .build();
        o.getItems()
                .add(
                        ProductOrderItem.builder()
                                .order(o)
                                .listing(l)
                                .title(l.getTitle())
                                .unit(l.getUnit())
                                .quantity(q)
                                .unitPrice(l.getUnitPrice())
                                .vatInclusive(l.isVatInclusive())
                                .lineTotal(line)
                                .build());
        LocalDateTime t0 =
                LocalDateTime.now().minusDays(status == ProductOrder.Status.PLACED ? 1 : 6);
        o.getHistory()
                .add(
                        ProductOrderHistory.builder()
                                .order(o)
                                .status(ProductOrder.Status.PLACED)
                                .createdAt(t0)
                                .build());
        if (status != ProductOrder.Status.PLACED) {
            o.setAcceptedAt(t0.plusHours(5));
            o.getHistory()
                    .add(
                            ProductOrderHistory.builder()
                                    .order(o)
                                    .status(ProductOrder.Status.ACCEPTED)
                                    .note("Ready in 2 days")
                                    .createdAt(t0.plusHours(5))
                                    .build());
            o.setPaidAt(t0.plusDays(1));
            o.setPaymentReference("CBE-TRX-SAMPLE");
            o.getHistory()
                    .add(
                            ProductOrderHistory.builder()
                                    .order(o)
                                    .status(ProductOrder.Status.PAID)
                                    .note("Payment confirmed")
                                    .createdAt(t0.plusDays(1))
                                    .build());
            o.setDispatchedAt(t0.plusDays(3));
            o.getHistory()
                    .add(
                            ProductOrderHistory.builder()
                                    .order(o)
                                    .status(ProductOrder.Status.DISPATCHED)
                                    .note("Truck 3-A12345")
                                    .createdAt(t0.plusDays(3))
                                    .build());
        }
        return o;
    }

    private Tender tender(
            Organization dev,
            MarketCategory cat,
            String title,
            String scope,
            String site,
            BigDecimal min,
            BigDecimal max,
            boolean showBudget,
            LocalDateTime deadline,
            Tender.Status status) {
        Tender t =
                Tender.builder()
                        .reference(
                                "TND-"
                                        + java.time.Year.now().getValue()
                                        + "-SMP"
                                        + (status == Tender.Status.OPEN ? "01" : "02"))
                        .developer(dev)
                        .sample(true)
                        .category(cat)
                        .title(title)
                        .scopeEn(scope)
                        .siteLocation(site)
                        .region("Addis Ababa")
                        .budgetMin(min)
                        .budgetMax(max)
                        .budgetVisible(showBudget)
                        .eligibleOrgTypes(
                                cat.getSlug().contains("finishing")
                                        ? "FINISHING_CONTRACTOR,CONTRACTOR"
                                        : "CONTRACTOR")
                        .minVerification(Organization.VerificationLevel.HALF)
                        .requiredDocuments("Licence,Tax clearance,Grade certificate")
                        .visibility(Tender.Visibility.PUBLIC)
                        .evaluationMethod(Tender.EvaluationMethod.LOWEST_PRICE)
                        .status(status)
                        .publishedAt(deadline.minusDays(21))
                        .questionsDeadline(deadline.minusDays(3))
                        .submissionDeadline(deadline)
                        .openingAt(deadline)
                        .expectedAwardAt(deadline.plusDays(14).toLocalDate())
                        .build();
        return t;
    }

    private static TenderBid bid(
            Tender t, Organization org, String amount, int days, TenderBid.Status status) {
        TenderBid b =
                TenderBid.builder()
                        .tender(t)
                        .bidder(org)
                        .totalAmount(new BigDecimal(amount))
                        .currency("ETB")
                        .vatInclusive(true)
                        .durationDays(days)
                        .validityDays(90)
                        .startAvailableFrom(LocalDate.now().plusDays(30))
                        .methodology(
                                "Cast-in-situ frame with system formwork; two crews working in parallel.")
                        .team("Project manager, 2 site engineers, 1 QS, 60 skilled workers.")
                        .referencesText(
                                "Comparable works completed in Addis Ababa and Adama in the last five years.")
                        .status(status)
                        .versionNo(1)
                        .submittedAt(
                                LocalDateTime.now()
                                        .minusDays(status == TenderBid.Status.SUBMITTED ? 2 : 22))
                        .build();
        b.getItems()
                .add(
                        TenderBidItem.builder()
                                .bid(b)
                                .description("Concrete C-25 supplied and placed")
                                .unit("m3")
                                .quantity(new BigDecimal("1200"))
                                .unitPrice(new BigDecimal("9500"))
                                .lineTotal(new BigDecimal("11400000"))
                                .sortOrder(0)
                                .build());
        b.getItems()
                .add(
                        TenderBidItem.builder()
                                .bid(b)
                                .description("Reinforcement steel supplied and fixed")
                                .unit("ton")
                                .quantity(new BigDecimal("160"))
                                .unitPrice(new BigDecimal("118000"))
                                .lineTotal(new BigDecimal("18880000"))
                                .sortOrder(1)
                                .build());
        return b;
    }
}
