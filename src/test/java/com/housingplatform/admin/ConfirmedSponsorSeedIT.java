package com.housingplatform.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.CompanyReport;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Report;
import com.housingplatform.admin.service.ConfirmedSponsorSeedService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.property.domain.Property;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The real confirmed-sponsors file loads cleanly, and loading it twice changes nothing. */
class ConfirmedSponsorSeedIT extends BaseIntegrationTest {

    @Autowired ConfirmedSponsorSeedService seed;
    @Autowired SponsorshipRepository packages;
    @Autowired OrganizationRepository organizations;
    @Autowired SponsorshipReservationRepository reservations;
    @Autowired BoothRepository booths;
    @Autowired com.housingplatform.media.service.MediaStorageService storage;
    @Autowired MarketListingRepository listings;
    @Autowired com.housingplatform.reservation.service.BoothService boothService;

    @Autowired
    com.housingplatform.identity.repository.SponsorshipApplicationRepository applicationRepository;

    private void ensurePackage(Sponsorship.SponsorshipType type, String price) {
        boolean present =
                packages.findAll().stream()
                        .anyMatch(
                                s ->
                                        s.getType() == type
                                                && s.getStatus()
                                                        == Sponsorship.SponsorshipStatus.ACTIVE
                                                && s.getPartnerRole()
                                                        == Sponsorship.PartnerRole.SPONSOR);
        if (!present) {
            packages.save(
                    Sponsorship.builder()
                            .name("Seed IT " + type + " " + System.nanoTime())
                            .type(type)
                            .basePrice(new BigDecimal(price))
                            .status(Sponsorship.SponsorshipStatus.ACTIVE)
                            .build());
        }
    }

    private Booth booth(String code, Booth.Type type, String price) {
        List<Booth> existing = booths.findByCodeInIgnoreCase(List.of(code));
        if (!existing.isEmpty()) return existing.get(0);
        Booth b = new Booth();
        b.setCode(code);
        b.setBlock(code.substring(0, 1));
        b.setMapCol(Integer.parseInt(code.substring(1)));
        b.setMapRow(code.charAt(0));
        b.setBoothType(type);
        b.setSizeSqm(9);
        b.setPriceEtb(new BigDecimal(price));
        b.setStatus(Booth.Status.AVAILABLE);
        return booths.saveAndFlush(b);
    }

    /** The packages and the floor plan as production has them; A105 is held by someone else. */
    private void fixtures() {
        ensurePackage(Sponsorship.SponsorshipType.PLATINUM, "1700000");
        ensurePackage(Sponsorship.SponsorshipType.GOLD, "900000");
        ensurePackage(Sponsorship.SponsorshipType.SILVER, "250000");

        // The floor plan as production has it for these codes; A105 is held by another company.
        booth("C101", Booth.Type.PREMIUM, "600000");
        booth("C102", Booth.Type.PREMIUM, "600000");
        booth("C103", Booth.Type.PREMIUM, "600000");
        booth("C104", Booth.Type.CORNER, "400000");
        booth("C105", Booth.Type.STANDARD, "250000");
        booth("C106", Booth.Type.CORNER, "400000");
        booth("C107", Booth.Type.CORNER, "400000");
        booth("C108", Booth.Type.STANDARD, "250000");
        booth("C109", Booth.Type.CORNER, "400000");
        booth("B107", Booth.Type.CORNER, "400000");
        booth("B108", Booth.Type.STANDARD, "250000");
        booth("B109", Booth.Type.CORNER, "400000");
        booth("A101", Booth.Type.PREMIUM, "600000");
        booth("A102", Booth.Type.PREMIUM, "600000");
        booth("A106", Booth.Type.CORNER, "400000");
        booth("A108", Booth.Type.CORNER, "400000");
        booth("D101", Booth.Type.PREMIUM, "600000");
        booth("D102", Booth.Type.PREMIUM, "600000");
        Booth taken = booth("A105", Booth.Type.CORNER, "400000");
        taken.setStatus(Booth.Status.HELD);
        booths.saveAndFlush(taken);
    }

    @Test
    void anAmountOnTheListIsUsedInsteadOfThePackagePriceAndAnOccupiedBoothIsReported() {
        fixtures();
        var file = seed.read();
        file.getCompanies().stream()
                .filter(c -> c.getKey().equals("elfro"))
                .findFirst()
                .orElseThrow()
                .setAmount(new BigDecimal("750000"));

        Report report = seed.apply(file, false);

        CompanyReport elfro =
                report.details().stream()
                        .filter(d -> d.key().equals("elfro"))
                        .findFirst()
                        .orElseThrow();
        assertThat(elfro.amount()).isEqualByComparingTo("750000");
        Organization o = organizations.findByRegistrationNumber("CONFIRMED-elfro").orElseThrow();
        assertThat(
                        reservations
                                .findByOrganizationIdOrderByCreatedAtDesc(o.getId())
                                .get(0)
                                .getAmount())
                .isEqualByComparingTo("750000");
        assertThat(
                        applicationRepository
                                .findByOrganizationIdOrderByCreatedAtDesc(o.getId())
                                .get(0)
                                .getAmount())
                .isEqualByComparingTo("750000");

        // A105 is on Blue Power's row but someone else holds it: reported so it can be released.
        CompanyReport blue =
                report.details().stream()
                        .filter(d -> d.key().equals("blue-power-cable"))
                        .findFirst()
                        .orElseThrow();
        assertThat(blue.blockedBooths()).extracting(x -> x.code()).containsExactly("A105");
        assertThat(blue.blockedBooths().get(0).status()).isEqualTo("HELD");

        // The floor plan's own release frees it, and loading again allocates it.
        var free = new com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate();
        free.setStatus("AVAILABLE");
        boothService.updateMany(List.of("A105"), free);
        Report again = seed.apply(file, false);
        CompanyReport blueAgain =
                again.details().stream()
                        .filter(d -> d.key().equals("blue-power-cable"))
                        .findFirst()
                        .orElseThrow();
        assertThat(blueAgain.booths()).containsExactly("A105");
        assertThat(blueAgain.blockedBooths()).isEmpty();
    }

    @Test
    void aCompanyAlreadyRegisteredUnderAMisspeltNameIsRecognisedAndBroughtUpToDate() {
        fixtures();
        // The company registered itself, with a typo and no details, before the list was loaded.
        Organization own =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Merit Propertis P.L.C")
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                                .build());
        long before = organizations.count();

        Report first = seed.apply();

        // No second Merit: seven companies were created, the eighth is the one already there.
        assertThat(organizations.count()).isEqualTo(before + 7);
        assertThat(organizations.findByRegistrationNumber("CONFIRMED-merit-properties")).isEmpty();
        CompanyReport merit =
                first.details().stream()
                        .filter(d -> d.key().equals("merit-properties"))
                        .findFirst()
                        .orElseThrow();
        assertThat(merit.organization()).isEqualTo("existing");
        assertThat(merit.notes()).anyMatch(n -> n.contains("similar name"));
        assertThat(merit.notes()).anyMatch(n -> n.startsWith("Updated:") && n.contains("email"));
        Organization updated = organizations.findById(own.getId()).orElseThrow();
        assertThat(updated.getName())
                .isEqualTo("Merit Propertis P.L.C"); // the name is not overwritten
        assertThat(updated.getContact().getEmail()).isEqualTo("contact@meritproperties.et");
        assertThat(updated.getContact().getPhones()).hasSize(2);
        assertThat(updated.getDescription()).startsWith("Merit Properties PLC is a real estate");
        assertThat(merit.reservation()).startsWith("RSV-");

        // Importing again with a changed value updates the entry; an empty one changes nothing.
        var file = seed.read();
        var row =
                file.getCompanies().stream()
                        .filter(c -> c.getKey().equals("merit-properties"))
                        .findFirst()
                        .orElseThrow();
        row.setName("MERIT PROPERTIES"); // another spelling of the same company
        row.setEmail("sales@meritproperties.et");
        row.setDescription(null);
        row.setPhones(new java.util.ArrayList<>(List.of("0911975548", "+251 911 000 111")));
        row.setReservationStatus("DEPOSIT_PAID");
        row.setAmountPaid(new BigDecimal("500000"));
        Report second = seed.apply(file, false);

        assertThat(organizations.count()).isEqualTo(before + 7);
        Organization again = organizations.findById(own.getId()).orElseThrow();
        assertThat(again.getContact().getEmail()).isEqualTo("sales@meritproperties.et");
        assertThat(again.getDescription()).startsWith("Merit Properties PLC is a real estate");
        assertThat(again.getContact().getPhones()).hasSize(3); // one new number, no duplicate
        var r = reservations.findByOrganizationIdOrderByCreatedAtDesc(own.getId()).get(0);
        assertThat(r.getStatus()).isEqualTo(SponsorshipReservation.Status.DEPOSIT_PAID);
        assertThat(r.getAmountPaid()).isEqualByComparingTo("500000");
        assertThat(
                        second.details().stream()
                                .filter(d -> d.key().equals("merit-properties"))
                                .findFirst()
                                .orElseThrow()
                                .notes())
                .anyMatch(n -> n.startsWith("Reservation updated"));
    }

    @Test
    void twoEquallyLikelyOrganizationsAreNotGuessedBetween() {
        fixtures();
        for (String n : List.of("Elfro Trading", "Elfro Tradng")) {
            organizations.saveAndFlush(
                    Organization.builder()
                            .name(n)
                            .type(Organization.OrganizationType.SUPPLIER)
                            .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                            .build());
        }
        var file = seed.read();
        file.getCompanies().stream()
                .filter(c -> c.getKey().equals("elfro"))
                .findFirst()
                .orElseThrow()
                .setName("Elfro Trading PLC");
        file.getCompanies()
                .forEach(
                        c -> {
                            if (c.getKey().equals("elfro")) {
                                c.setEmail(null);
                                c.setWebsite(null);
                            }
                        });
        long before = organizations.count();
        Report report = seed.apply(file, false);
        CompanyReport elfro =
                report.details().stream()
                        .filter(d -> d.key().equals("elfro"))
                        .findFirst()
                        .orElseThrow();
        // "Elfro Trading" is the exact company; the misspelt twin scores lower and is not a tie.
        assertThat(elfro.organization()).isEqualTo("existing");
        assertThat(organizations.count()).isEqualTo(before + 7);
    }

    @Autowired com.housingplatform.property.repository.BuildingRepository buildings;

    @Test
    void importingAgainUpdatesBuildingsAndReleasesBoothsDroppedFromTheList() {
        fixtures();
        var file = seed.read();
        var merit =
                file.getCompanies().stream()
                        .filter(c -> c.getKey().equals("merit-properties"))
                        .findFirst()
                        .orElseThrow();
        var project = merit.getProjects().get(0);
        project.setTotalFloors(7);
        project.setTotalUnits(335);
        project.setBuildingType(
                com.housingplatform.property.domain.Building.BuildingType.MIXED_USE);
        project.setStatus(
                com.housingplatform.property.domain.Building.BuildingStatus.UNDER_CONSTRUCTION);
        seed.apply(file, false);

        Organization org =
                organizations.findByRegistrationNumber("CONFIRMED-merit-properties").orElseThrow();
        // The Commercial Center, and the Piassa Shops whose details the list already has.
        assertThat(buildings.findByRealEstateCompanyId(org.getId())).hasSize(2);
        var reservation = reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()).get(0);
        assertThat(booths.findByReservationId(reservation.getId())).hasSize(6);

        // The list changes: the building is finished and taller, and four booths are given up.
        project.setTotalFloors(9);
        project.setStatus(com.housingplatform.property.domain.Building.BuildingStatus.COMPLETED);
        merit.setBooths(new java.util.ArrayList<>(List.of("C101", "C102")));
        Report again = seed.apply(file, false);

        var building =
                buildings.findByRealEstateCompanyId(org.getId()).stream()
                        .filter(b -> b.getName().equals(project.getName()))
                        .toList();
        assertThat(building).hasSize(1);
        assertThat(building.get(0).getTotalFloors()).isEqualTo(9);
        assertThat(building.get(0).getStatus())
                .isEqualTo(com.housingplatform.property.domain.Building.BuildingStatus.COMPLETED);
        assertThat(building.get(0).getTotalUnits()).isEqualTo(335);
        assertThat(booths.findByReservationId(reservation.getId()))
                .extracting(Booth::getCode)
                .containsExactlyInAnyOrder("C101", "C102");
        Booth c103 = booths.findByCodeInIgnoreCase(List.of("C103")).get(0);
        assertThat(c103.getStatus()).isEqualTo(Booth.Status.AVAILABLE);
        assertThat(c103.getReservation()).isNull();
        CompanyReport d =
                again.details().stream()
                        .filter(x -> x.key().equals("merit-properties"))
                        .findFirst()
                        .orElseThrow();
        assertThat(d.booths()).containsExactly("C101", "C102");
        assertThat(d.notes()).anyMatch(n -> n.contains("released") && n.contains("C103"));
        assertThat(d.notes()).anyMatch(n -> n.startsWith("Building") && n.contains("floors"));
    }

    @Autowired com.housingplatform.media.repository.MediaAttachmentRepository mediaRepository;
    @Autowired com.housingplatform.property.repository.PropertyRepository propertyRepository;
    @Autowired com.housingplatform.identity.repository.UserRepository userRepository;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Test
    void loadsLogosPhotosPropertiesPrimaryUsersAndPlaceholderDocumentsAndLoadingAgainAddsNothing() {
        fixtures();
        Report first = seed.apply();

        // Every picture the list names is bundled with the application.
        for (var company : seed.read().getCompanies()) {
            var files =
                    new java.util.ArrayList<
                            com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Image>();
            if (company.getLogo() != null) files.add(company.getLogo());
            files.addAll(company.getMedia());
            company.getOffers().forEach(o -> files.addAll(o.getImages()));
            company.getProperties().forEach(u -> files.addAll(u.getImages()));
            company.getProjects().forEach(p -> files.addAll(p.getImages()));
            for (var f : files) {
                assertThat(
                                new org.springframework.core.io.ClassPathResource(
                                                "seed/media/"
                                                        + company.getKey()
                                                        + "/"
                                                        + f.getFile())
                                        .exists())
                        .as(company.getKey() + "/" + f.getFile())
                        .isTrue();
            }
        }
        assertThat(first.details())
                .noneMatch(d -> d.notes().stream().anyMatch(n -> n.contains("not bundled")));

        Organization merit =
                organizations.findByRegistrationNumber("CONFIRMED-merit-properties").orElseThrow();
        var meritMedia = mediaRepository.findByOrganizationIdOrderByDisplayOrderAsc(merit.getId());
        assertThat(meritMedia)
                .filteredOn(
                        m ->
                                m.getMediaKind()
                                        == com.housingplatform.media.domain.MediaAttachment
                                                .MediaKind.LOGO)
                .hasSize(1);
        assertThat(meritMedia).hasSize(7); // logo + six photos
        assertThat(meritMedia)
                .allSatisfy(
                        m ->
                                assertThat(m.getImageUrl())
                                        .matches(
                                                "/api/v1/uploads/organizations/"
                                                        + merit.getId()
                                                        + "/[0-9a-f-]{36}\\.(png|jpg)"));
        // Each is a real file in the uploads directory, as an uploaded picture would be.
        assertThat(meritMedia)
                .allSatisfy(
                        m ->
                                assertThat(storage.resolveUploadPath(m.getImageUrl()))
                                        .isNotEmptyFile());

        // A picture left by an earlier load, pointing into the application, moves there too.
        var old = meritMedia.get(1);
        String name = old.getFileName();
        old.setImageUrl("/api/v1/public/seed-media/merit-properties/" + name);
        mediaRepository.saveAndFlush(old);
        merit.setLicense("/api/v1/public/seed-media/placeholder/document.png");
        organizations.saveAndFlush(merit);
        seed.apply();
        var relocated = mediaRepository.findByOrganizationIdOrderByDisplayOrderAsc(merit.getId());
        assertThat(relocated).hasSize(7);
        assertThat(relocated)
                .allSatisfy(m -> assertThat(m.getImageUrl()).startsWith("/api/v1/uploads/"));
        assertThat(organizations.findById(merit.getId()).orElseThrow().getLicense())
                .startsWith("/api/v1/uploads/organizations/" + merit.getId() + "/");

        // The Piassa Shops building carries its own pictures, and loading again adds no copy.
        var shopsBuilding =
                buildings.findByRealEstateCompanyId(merit.getId()).stream()
                        .filter(b -> b.getName().startsWith("Merit Piassa Shops"))
                        .findFirst()
                        .orElseThrow();
        assertThat(mediaRepository.findByBuildingIdOrderByDisplayOrderAsc(shopsBuilding.getId()))
                .hasSize(4)
                .allSatisfy(
                        m ->
                                assertThat(m.getImageUrl())
                                        .startsWith(
                                                "/api/v1/uploads/buildings/"
                                                        + shopsBuilding.getId()
                                                        + "/"));

        // The company publishes no price for its apartments: the three types load with the
        // placeholder price, each reported. The 35 Piassa shops of its price list load with
        // their prices, the floor plan of their level and a render. Loading again adds no copy.
        var loaded = propertyRepository.findByRealEstateCompanyId(merit.getId());
        assertThat(loaded).hasSize(38);
        var apartments =
                loaded.stream()
                        .filter(u -> u.getType() == Property.PropertyType.APARTMENT)
                        .toList();
        assertThat(apartments)
                .hasSize(3)
                .allSatisfy(u -> assertThat(u.getPriceETB()).isEqualByComparingTo("1"));
        var shops = loaded.stream().filter(u -> u.getType() == Property.PropertyType.SHOP).toList();
        assertThat(shops)
                .hasSize(35)
                .allSatisfy(
                        u -> {
                            assertThat(u.getPriceETB())
                                    .isGreaterThanOrEqualTo(new BigDecimal("3000000"));
                            assertThat(u.getBedrooms()).isNull();
                            assertThat(u.getBuilding()).isNotNull();
                            assertThat(
                                            mediaRepository.findByPropertyIdOrderByDisplayOrderAsc(
                                                    u.getId()))
                                    .hasSize(2);
                        });
        assertThat(shops)
                .filteredOn(u -> u.getTitle().startsWith("Ground-floor shop, 12 m²"))
                .singleElement()
                .satisfies(
                        u -> {
                            assertThat(u.getPriceETB()).isEqualByComparingTo("5400000");
                            assertThat(u.getFloorNumber()).isZero();
                            assertThat(u.getArea()).isEqualTo(12.0);
                        });
        assertThat(
                        first.details().stream()
                                .filter(d -> d.key().equals("merit-properties"))
                                .findFirst()
                                .orElseThrow()
                                .notes())
                .filteredOn(n -> n.contains("placeholder price"))
                .hasSize(3);
        seed.apply();
        assertThat(propertyRepository.findByRealEstateCompanyId(merit.getId())).hasSize(38);
        assertThat(mediaRepository.findByBuildingIdOrderByDisplayOrderAsc(shopsBuilding.getId()))
                .hasSize(4);

        // Once the list carries a price, it replaces the placeholder.
        var priced = seed.read();
        priced.getCompanies().stream()
                .filter(c -> c.getKey().equals("merit-properties"))
                .findFirst()
                .orElseThrow()
                .getProperties()
                .stream()
                .filter(u -> u.getType() == Property.PropertyType.APARTMENT)
                .forEach(u -> u.setPriceEtb(new BigDecimal("9500000")));
        seed.apply(priced, false);
        var units =
                propertyRepository.findByRealEstateCompanyId(merit.getId()).stream()
                        .filter(u -> u.getType() == Property.PropertyType.APARTMENT)
                        .toList();
        assertThat(units).hasSize(3);
        assertThat(units).extracting(u -> u.getBedrooms()).containsExactlyInAnyOrder(1, 2, 3);
        assertThat(units)
                .allSatisfy(
                        u -> {
                            assertThat(u.getPriceETB()).isEqualByComparingTo("9500000");
                            assertThat(
                                            mediaRepository.findByPropertyIdOrderByDisplayOrderAsc(
                                                    u.getId()))
                                    .hasSize(1);
                        });

        // Its primary user signs in with the company email and the default password.
        Organization reloaded = organizations.findById(merit.getId()).orElseThrow();
        var primary = reloaded.getPrimaryContact();
        assertThat(primary).isNotNull();
        assertThat(primary.getEmail()).isEqualTo("contact@meritproperties.et");
        assertThat(passwordEncoder.matches("Ethiobuildconnect@expo", primary.getPasswordHash()))
                .isTrue();
        // A company with no email signs in by phone; one with neither gets no account.
        Organization blue =
                organizations.findByRegistrationNumber("CONFIRMED-blue-power-cable").orElseThrow();
        assertThat(blue.getPrimaryContact()).isNotNull();
        assertThat(blue.getPrimaryContact().getEmail()).isNull();
        assertThat(
                        organizations
                                .findByRegistrationNumber("CONFIRMED-wise-plc")
                                .orElseThrow()
                                .getPrimaryContact())
                .isNull();

        // Documents: placeholders, approved; the numbers the company has not given are marked
        // placeholders, so a confirmed sponsor is fully verified, and a real one from the list
        // wins.
        assertThat(reloaded.getTinRegistration())
                .startsWith("/api/v1/uploads/organizations/" + merit.getId() + "/");
        assertThat(reloaded.getLicenseReviewStatus())
                .isEqualTo(
                        com.housingplatform.identity.domain.OrganizationDocumentReviewStatus
                                .APPROVED);
        assertThat(reloaded.getTinNumber()).isEqualTo("PENDING (confirmed sponsor)");
        assertThat(reloaded.getVerificationLevel()).isEqualTo(Organization.VerificationLevel.FULL);
        var withTin = seed.read();
        withTin.getCompanies().stream()
                .filter(c -> c.getKey().equals("merit-properties"))
                .findFirst()
                .orElseThrow()
                .setTinNumber("0012345678");
        seed.apply(withTin, false);
        assertThat(organizations.findById(merit.getId()).orElseThrow().getTinNumber())
                .isEqualTo("0012345678");

        // Loading again changes nothing: no second picture, property or user, and no password
        // reset.
        primary.setPasswordHash(passwordEncoder.encode("Changed-by-the-company-1"));
        userRepository.saveAndFlush(primary);
        long media = mediaRepository.count();
        long props = propertyRepository.count();
        long users = userRepository.count();
        Report second = seed.apply();
        assertThat(mediaRepository.count()).isEqualTo(media);
        assertThat(propertyRepository.count()).isEqualTo(props);
        assertThat(userRepository.count()).isEqualTo(users);
        assertThat(
                        passwordEncoder.matches(
                                "Changed-by-the-company-1",
                                userRepository
                                        .findById(primary.getId())
                                        .orElseThrow()
                                        .getPasswordHash()))
                .isTrue();
        assertThat(second.details()).allSatisfy(d -> assertThat(d.imagesAdded()).isZero());
    }

    @Test
    void loadingOverCompaniesWhoseApplicationsAreStillWaitingApprovesThemInPlace() {
        fixtures();
        seed.apply();
        // As an earlier load left them: the application filed but not yet approved.
        var all =
                applicationRepository.findAll().stream()
                        .filter(a -> a.getReservationId() != null)
                        .toList();
        assertThat(all).isNotEmpty();
        all.forEach(
                a ->
                        a.setStatus(
                                com.housingplatform.identity.domain.SponsorshipApplication
                                        .ApplicationStatus.PENDING));
        applicationRepository.saveAllAndFlush(all);
        int before = all.size();

        Report again = seed.apply();

        assertThat(again.details())
                .allSatisfy(c -> assertThat(c.notes()).noneMatch(n -> n.contains("NOT approved")));
        var after =
                applicationRepository.findAll().stream()
                        .filter(a -> a.getReservationId() != null)
                        .toList();
        assertThat(after).hasSize(before);
        assertThat(after)
                .allSatisfy(
                        a ->
                                assertThat(a.getStatus())
                                        .isEqualTo(
                                                com.housingplatform.identity.domain
                                                        .SponsorshipApplication.ApplicationStatus
                                                        .APPROVED));
    }

    @Test
    void loadsEveryCompanyOnTheListWithItsReservationAndBoothsAndIsRepeatable() {
        fixtures();

        Report first = seed.apply();

        assertThat(first.companies()).isEqualTo(8);
        Map<String, CompanyReport> byKey =
                first.details().stream()
                        .collect(Collectors.toMap(CompanyReport::key, Function.identity()));
        assertThat(byKey.keySet())
                .containsExactlyInAnyOrder(
                        "merit-properties",
                        "elfro",
                        "hast-enterprise",
                        "wise-plc",
                        "compass-properties",
                        "blue-power-cable",
                        "midroc-construction",
                        "gemshu-beyene-construction");
        // Every company has a reservation; none of the data is flagged as sample.
        assertThat(first.details()).allSatisfy(d -> assertThat(d.reservation()).startsWith("RSV-"));

        // Each has a reservation and an application for the amount of its tier's package.
        for (var company : seed.read().getCompanies()) {
            BigDecimal price =
                    packages.findAll().stream()
                            .filter(p -> p.getType() == company.getSponsorTier())
                            .filter(p -> p.getStatus() == Sponsorship.SponsorshipStatus.ACTIVE)
                            .filter(p -> p.getPartnerRole() == Sponsorship.PartnerRole.SPONSOR)
                            .findFirst()
                            .orElseThrow()
                            .getBasePrice();
            CompanyReport d = byKey.get(company.getKey());
            assertThat(d.amount()).isEqualByComparingTo(price);
            assertThat(d.application()).isEqualTo("APPROVED");
            Organization o =
                    organizations
                            .findByRegistrationNumber("CONFIRMED-" + company.getKey())
                            .orElseThrow();
            var apps = applicationRepository.findByOrganizationIdOrderByCreatedAtDesc(o.getId());
            var approved =
                    apps.stream()
                            .filter(
                                    a ->
                                            a.getStatus()
                                                    == com.housingplatform.identity.domain
                                                            .SponsorshipApplication
                                                            .ApplicationStatus.APPROVED)
                            .toList();
            assertThat(approved).hasSize(1);
            assertThat(approved.get(0).getAmount()).isEqualByComparingTo(price);
            assertThat(approved.get(0).getSponsorship().getType())
                    .isEqualTo(company.getSponsorTier());
            assertThat(approved.get(0).getReservationId()).isNotNull();
        }

        Organization merit =
                organizations.findByRegistrationNumber("CONFIRMED-merit-properties").orElseThrow();
        assertThat(merit.isSample()).isFalse();
        assertThat(merit.getStatus()).isEqualTo(Organization.OrganizationStatus.APPROVED);
        assertThat(merit.getType()).isEqualTo(Organization.OrganizationType.REAL_ESTATE_COMPANY);
        assertThat(merit.getContact().getEmail()).isEqualTo("contact@meritproperties.et");
        assertThat(merit.getContact().getPhones()).hasSize(2);
        assertThat(merit.getContact().getPhones().get(0).getNumber()).isEqualTo("911975548");

        // A company that could not be identified holds its booth but is not published.
        assertThat(
                        organizations
                                .findByRegistrationNumber("CONFIRMED-wise-plc")
                                .orElseThrow()
                                .getStatus())
                .isEqualTo(Organization.OrganizationStatus.PENDING_APPROVAL);
        Organization blueNile =
                organizations.findByRegistrationNumber("CONFIRMED-blue-power-cable").orElseThrow();
        assertThat(blueNile.getName())
                .isEqualTo("Power Blue Nile Cable and Wire Manufacturing PLC");
        assertThat(blueNile.getStatus()).isEqualTo(Organization.OrganizationStatus.APPROVED);
        assertThat(byKey.get("blue-power-cable").listingsAdded()).isEqualTo(5);

        // Real offers are listed with no invented price.
        Organization hast =
                organizations.findByRegistrationNumber("CONFIRMED-hast-enterprise").orElseThrow();
        assertThat(listings.findByOrganizationIdOrderByUpdatedAtDesc(hast.getId()))
                .hasSize(6)
                .allSatisfy(
                        l -> {
                            assertThat(l.getUnitPrice()).isNull();
                            assertThat(l.getPriceModel().name()).isEqualTo("ON_REQUEST");
                            assertThat(l.getStatus().name()).isEqualTo("PUBLISHED");
                        });
        assertThat(byKey.get("elfro").listingsAdded()).isEqualTo(5);
        assertThat(byKey.get("midroc-construction").listingsAdded()).isEqualTo(2);
        assertThat(byKey.get("gemshu-beyene-construction").listingsAdded()).isEqualTo(2);
        // Only a project whose floors, units, type and status are all on the list becomes a
        // building: Merit's Piassa Shops, from its floor plans. None is guessed.
        assertThat(first.details())
                .allSatisfy(
                        d ->
                                assertThat(d.buildingsAdded())
                                        .isEqualTo(d.key().equals("merit-properties") ? 1 : 0));

        // Reservations never trigger the reminder jobs and owe the package price.
        SponsorshipReservation meritRes =
                reservations
                        .findByReferenceIgnoreCase(byKey.get("merit-properties").reservation())
                        .orElseThrow();
        assertThat(meritRes.getPackageType()).isEqualTo("PLATINUM");
        assertThat(meritRes.getStatus()).isEqualTo(SponsorshipReservation.Status.SIGNED);
        assertThat(meritRes.getAmountPaid()).isEqualByComparingTo("0");
        assertThat(meritRes.getReminderCount()).isGreaterThanOrEqualTo(2);
        assertThat(meritRes.getPaymentReminderCount()).isGreaterThanOrEqualTo(3);
        assertThat(meritRes.overdue(java.time.LocalDateTime.now().plusYears(1))).isFalse();

        // Booths go to exactly the companies the organizer named.
        assertThat(byKey.get("merit-properties").booths())
                .containsExactly("C101", "C102", "C103", "C104", "C105", "C106");
        assertThat(byKey.get("elfro").booths()).containsExactly("A106", "A108");
        assertThat(byKey.get("compass-properties").booths()).containsExactly("A101", "A102");
        assertThat(byKey.get("hast-enterprise").booths()).containsExactly("D101");
        assertThat(byKey.get("wise-plc").booths()).containsExactly("D102");
        // A105 is held by someone else in this test, as it is in production today.
        assertThat(byKey.get("blue-power-cable").booths()).isEmpty();
        assertThat(byKey.get("blue-power-cable").notes())
                .anyMatch(n -> n.contains("A105") && n.contains("NOT allocated"));
        assertThat(byKey.get("midroc-construction").booths())
                .containsExactly("B107", "B108", "B109");
        assertThat(byKey.get("gemshu-beyene-construction").booths())
                .containsExactly("C107", "C108", "C109");
        Booth c101 = booths.findByCodeInIgnoreCase(List.of("C101")).get(0);
        assertThat(c101.getStatus()).isEqualTo(Booth.Status.HELD);
        assertThat(c101.getHoldExpiresAt()).isNull();
        assertThat(c101.getReservation().getId()).isEqualTo(meritRes.getId());
        // More booths than the package carries online is an organizer decision the report states.
        assertThat(byKey.get("merit-properties").notes())
                .anyMatch(n -> n.contains("6 booths allocated"));
        assertThat(byKey.get("hast-enterprise").notes())
                .anyMatch(n -> n.contains("D101") && n.contains("premium"));

        // Once the other holder lets A105 go, running the load again gives it to Blue Power.
        Booth a105 = booths.findByCodeInIgnoreCase(List.of("A105")).get(0);
        a105.setStatus(Booth.Status.AVAILABLE);
        a105.setReservation(null);
        booths.saveAndFlush(a105);

        long orgsBefore = organizations.count();
        long reservationsBefore = reservations.count();
        long listingsBefore = listings.count();
        Report second = seed.apply();
        assertThat(
                        second.details().stream()
                                .filter(d -> d.key().equals("blue-power-cable"))
                                .findFirst()
                                .orElseThrow()
                                .booths())
                .containsExactly("A105");
        assertThat(second.organizationsCreated()).isZero();
        assertThat(organizations.count()).isEqualTo(orgsBefore);
        assertThat(reservations.count()).isEqualTo(reservationsBefore);
        assertThat(listings.count()).isEqualTo(listingsBefore);
        assertThat(second.details())
                .allSatisfy(d -> assertThat(d.organization()).isEqualTo("existing"));

        // The status read agrees, and changes nothing.
        var status = seed.status();
        assertThat(status.companies()).isEqualTo(8);
        assertThat(status.loaded()).isEqualTo(8);
        assertThat(status.details())
                .allSatisfy(
                        d -> {
                            assertThat(d.reservation()).startsWith("RSV-");
                            assertThat(d.amount()).isPositive();
                            assertThat(d.application()).isEqualTo("APPROVED");
                        });
        assertThat(organizations.count()).isEqualTo(orgsBefore);

        // Loading with approval publishes the one company that was held back as pending.
        Report approved = seed.apply(true);
        assertThat(
                        organizations
                                .findByRegistrationNumber("CONFIRMED-wise-plc")
                                .orElseThrow()
                                .getStatus())
                .isEqualTo(Organization.OrganizationStatus.APPROVED);
        assertThat(
                        approved.details().stream()
                                .filter(d -> d.key().equals("wise-plc"))
                                .findFirst()
                                .orElseThrow()
                                .notes())
                .anyMatch(n -> n.startsWith("Approved"));
        assertThat(organizations.count()).isEqualTo(orgsBefore);
    }
}
