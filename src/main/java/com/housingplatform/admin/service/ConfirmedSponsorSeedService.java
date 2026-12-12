package com.housingplatform.admin.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.ReservationApplicationSync;
import com.housingplatform.reservation.service.ReservationOrganizationLinker;
import com.housingplatform.shared.exception.BusinessException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads the confirmed sponsors of the expo from {@code seed/confirmed-sponsors.json}: each
 * company's directory entry, the projects or products it really offers, its reservation for the
 * package it confirmed and the booths the organizer allocated to it.
 *
 * <p>The data is real, researched from the companies' own websites, so nothing here carries the
 * {@code sample} flag and nothing is invented to fill a gap: a field the research could not confirm
 * is absent from the file and stays empty.
 *
 * <p>Safe to run again. A company already loaded (matched by its seed key, or by name) is left as
 * it is and only what is still missing is added. No email is sent to anyone: reservations are
 * created without a confirmation and with their reminders switched off, because these companies
 * agreed their package with the organizer directly.
 *
 * <p>Booths are an organizer allocation. They are assigned as the file says even where that is more
 * booths, or a better row, than the package gives a company that reserves online; the report lists
 * each such exception so it is a decision on record rather than a surprise.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConfirmedSponsorSeedService {

    static final String RESOURCE = "seed/confirmed-sponsors.json";
    static final String REG_PREFIX = "CONFIRMED-";
    static final String SOURCE = "confirmed-list";

    /** High enough that neither the "gone quiet" nor the "payment due" job ever writes to them. */
    private static final int REMINDERS_OFF = 99;

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrganizationRepository organizations;
    private final SponsorshipRepository sponsorships;
    private final SponsorshipReservationRepository reservations;
    private final BoothRepository booths;
    private final BuildingRepository buildings;
    private final MarketListingRepository listings;
    private final MarketCategoryService categories;
    private final ReservationOrganizationLinker linker;
    private final ReservationApplicationSync applications;
    private final ObjectMapper json = new ObjectMapper();

    // ---------------------------------------------------------------- file shape

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SeedFile {
        private List<Company> companies = new ArrayList<>();
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Company {
        /** Stable identifier of the entry; becomes the organization's registration key. */
        private String key;

        /** False for an entry that is on the confirmed list but could not be identified yet. */
        private boolean seed = true;

        private String name;
        private Organization.OrganizationType type;

        /**
         * APPROVED (public) when absent. An entry whose details are still to be confirmed is loaded
         * as PENDING_APPROVAL so it holds its booth without showing an empty profile.
         */
        private Organization.OrganizationStatus organizationStatus;

        private String description;
        private String address;
        private String city;
        private String country;
        private String email;
        private String website;
        private List<String> phones = new ArrayList<>();
        private String facebookUrl;
        private String instagramUrl;
        private String linkedinUrl;
        private String twitterUrl;
        private String youtubeUrl;

        /** Package the company confirmed: PLATINUM, GOLD, SILVER... */
        private Sponsorship.SponsorshipType sponsorTier;

        /** REQUESTED, AGREEMENT_SENT, SIGNED, DEPOSIT_PAID or PAID; SIGNED when absent. */
        private String reservationStatus;

        private BigDecimal amountPaid;
        private List<String> booths = new ArrayList<>();
        private List<Project> projects = new ArrayList<>();
        private List<Offer> offers = new ArrayList<>();
    }

    /** A development of a real estate company; loaded as a building. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Project {
        private String name;
        private String description;
        private String address;
        private String city;
        private Integer totalFloors;
        private Integer totalUnits;
        private Building.BuildingType buildingType;
        private Building.BuildingStatus status;
        private String amenities;
    }

    /** A product line or service the company offers; loaded as a marketplace listing. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Offer {
        private String category;
        private String title;
        private String description;
        private String brand;
    }

    // ---------------------------------------------------------------- report

    public record CompanyReport(
            String key,
            String name,
            String organization,
            int buildingsAdded,
            int listingsAdded,
            String reservation,
            List<String> booths,
            List<String> notes) {}

    public record Report(int companies, int organizationsCreated, List<CompanyReport> details) {}

    // ---------------------------------------------------------------- loading

    public SeedFile read() {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return json.readValue(in, SeedFile.class);
        } catch (IOException e) {
            throw new BusinessException("The confirmed sponsors file could not be read");
        }
    }

    @Transactional
    public Report apply() {
        return apply(read());
    }

    @Transactional
    public Report apply(SeedFile file) {
        categories.seedIfMissing();
        List<CompanyReport> details = new ArrayList<>();
        int created = 0;
        for (Company c : file.getCompanies()) {
            List<String> notes = new ArrayList<>();
            if (!c.isSeed()) {
                notes.add("Not loaded: the company on the list could not be identified yet");
                details.add(
                        new CompanyReport(
                                c.getKey(), c.getName(), "skipped", 0, 0, null, List.of(), notes));
                continue;
            }
            require(c.getKey(), "key");
            require(c.getName(), "name of " + c.getKey());
            if (c.getType() == null) {
                throw new BusinessException("Company " + c.getKey() + " has no organization type");
            }
            Optional<Organization> existing = find(c);
            Organization org = existing.orElseGet(() -> createOrganization(c));
            if (existing.isEmpty()) created++;

            int addedBuildings = addBuildings(c, org, notes);
            int addedListings = addListings(c, org, notes);
            SponsorshipReservation r =
                    c.getSponsorTier() == null ? null : reservation(c, org, notes);
            List<String> held = r == null ? List.of() : allocateBooths(c, r, notes);
            details.add(
                    new CompanyReport(
                            c.getKey(),
                            org.getName(),
                            existing.isPresent() ? "existing" : "created",
                            addedBuildings,
                            addedListings,
                            r == null ? null : r.getReference(),
                            held,
                            notes));
        }
        log.info(
                "Confirmed sponsors loaded: {} companies, {} organizations created",
                details.size(),
                created);
        return new Report(details.size(), created, details);
    }

    private Optional<Organization> find(Company c) {
        Optional<Organization> byKey =
                organizations.findByRegistrationNumber(REG_PREFIX + c.getKey());
        if (byKey.isPresent()) return byKey;
        // A company that registered itself before the list was loaded keeps its own record.
        return organizations.findByNameIgnoreCase(c.getName().trim()).stream()
                .filter(o -> !o.isSample())
                .findFirst();
    }

    private Organization createOrganization(Company c) {
        Organization o =
                Organization.builder()
                        .name(c.getName().trim())
                        .registrationNumber(REG_PREFIX + c.getKey())
                        .type(c.getType())
                        .status(
                                c.getOrganizationStatus() == null
                                        ? Organization.OrganizationStatus.APPROVED
                                        : c.getOrganizationStatus())
                        .sample(false)
                        .address(blankToNull(c.getAddress()))
                        .city(blankToNull(c.getCity()))
                        .country(c.getCountry() == null ? "Ethiopia" : c.getCountry())
                        .description(blankToNull(c.getDescription()))
                        .build();
        OrganizationContact contact =
                OrganizationContact.builder()
                        .organization(o)
                        .email(blankToNull(c.getEmail()))
                        .website(blankToNull(c.getWebsite()))
                        .facebookUrl(blankToNull(c.getFacebookUrl()))
                        .instagramUrl(blankToNull(c.getInstagramUrl()))
                        .linkedinUrl(blankToNull(c.getLinkedinUrl()))
                        .twitterUrl(blankToNull(c.getTwitterUrl()))
                        .youtubeUrl(blankToNull(c.getYoutubeUrl()))
                        .build();
        int order = 0;
        for (String raw : c.getPhones()) {
            String digits = raw == null ? "" : raw.replaceAll("[\\s\\-().]", "");
            if (!digits.startsWith("+251") || digits.length() < 12) {
                throw new BusinessException(
                        "Phone " + raw + " of " + c.getKey() + " must be written as +251…");
            }
            OrganizationPhone p = new OrganizationPhone();
            p.setContact(contact);
            p.setCountryCode("+251");
            p.setNumber(digits.substring(4));
            p.setDisplayOrder(order++);
            contact.getPhones().add(p);
        }
        o.setContact(contact);
        return organizations.save(o);
    }

    private int addBuildings(Company c, Organization org, List<String> notes) {
        if (c.getProjects().isEmpty()) return 0;
        List<Building> mine = buildings.findByRealEstateCompanyId(org.getId());
        int n = 0;
        for (Project p : c.getProjects()) {
            require(p.getName(), "project name of " + c.getKey());
            if (mine.stream().anyMatch(b -> b.getName().equalsIgnoreCase(p.getName().trim()))) {
                continue;
            }
            if (p.getTotalFloors() == null
                    || p.getTotalUnits() == null
                    || p.getStatus() == null
                    || p.getBuildingType() == null) {
                // A building record needs all four and none of them is ever guessed.
                notes.add(
                        "Project \""
                                + p.getName()
                                + "\" not loaded as a building: its floors, units, type or"
                                + " construction status are not published");
                continue;
            }
            buildings.save(
                    Building.builder()
                            .name(p.getName().trim())
                            .description(blankToNull(p.getDescription()))
                            .address(p.getAddress() == null ? org.getAddress() : p.getAddress())
                            .city(p.getCity() == null ? "Addis Ababa" : p.getCity())
                            .country("Ethiopia")
                            .totalFloors(p.getTotalFloors())
                            .totalUnits(p.getTotalUnits())
                            .realEstateCompanyId(org.getId())
                            .buildingType(p.getBuildingType())
                            .status(p.getStatus())
                            .category(Building.BuildingCategory.FOR_SALE)
                            .amenities(blankToNull(p.getAmenities()))
                            .isFullyFurnished(false)
                            .build());
            n++;
        }
        return n;
    }

    private int addListings(Company c, Organization org, List<String> notes) {
        int n = 0;
        for (Offer offer : c.getOffers()) {
            require(offer.getTitle(), "offer title of " + c.getKey());
            String slug = slug(offer.getTitle(), c.getKey());
            if (listings.existsBySlug(slug)) continue;
            MarketCategory category = categories.loadBySlug(offer.getCategory());
            if (!category.allows(org.getType())) {
                notes.add(
                        "Offer \""
                                + offer.getTitle()
                                + "\" not loaded: category "
                                + offer.getCategory()
                                + " is not open to "
                                + org.getType());
                continue;
            }
            listings.save(
                    MarketListing.builder()
                            .organization(org)
                            .category(category)
                            .kind(category.getKind())
                            .title(offer.getTitle().trim())
                            .slug(slug)
                            .descriptionEn(blankToNull(offer.getDescription()))
                            // No price is published by these companies: buyers ask for a quote.
                            .priceModel(MarketListing.PriceModel.ON_REQUEST)
                            .currency("ETB")
                            .unit(category.getBaseUnit())
                            .brand(blankToNull(offer.getBrand()))
                            .status(MarketListing.Status.PUBLISHED)
                            .publishedAt(LocalDateTime.now())
                            .build());
            n++;
        }
        return n;
    }

    private SponsorshipReservation reservation(Company c, Organization org, List<String> notes) {
        Optional<SponsorshipReservation> open =
                reservations.findByOrganizationIdOrderByCreatedAtDesc(org.getId()).stream()
                        .filter(r -> r.getStatus().open())
                        .findFirst();
        if (open.isPresent()) return open.get();

        Sponsorship pkg =
                sponsorships.findAll().stream()
                        .filter(s -> s.getType() == c.getSponsorTier())
                        .filter(s -> s.getStatus() == Sponsorship.SponsorshipStatus.ACTIVE)
                        .filter(s -> s.getPartnerRole() == Sponsorship.PartnerRole.SPONSOR)
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "No active "
                                                        + c.getSponsorTier()
                                                        + " sponsor package exists for "
                                                        + c.getKey()));
        Status status =
                c.getReservationStatus() == null || c.getReservationStatus().isBlank()
                        ? Status.SIGNED
                        : Status.valueOf(c.getReservationStatus().trim().toUpperCase(Locale.ROOT));
        if (status == Status.CANCELLED) {
            throw new BusinessException("A confirmed sponsor cannot be loaded as cancelled");
        }
        BigDecimal amount = pkg.getBasePrice() == null ? BigDecimal.ZERO : pkg.getBasePrice();
        BigDecimal paid =
                status == Status.PAID
                        ? amount
                        : c.getAmountPaid() == null ? BigDecimal.ZERO : c.getAmountPaid();
        LocalDateTime now = LocalDateTime.now();
        if (c.getEmail() == null || c.getEmail().isBlank()) {
            notes.add("No email is known for this company: the reservation has no contact email");
        }
        SponsorshipReservation r =
                reservations.save(
                        SponsorshipReservation.builder()
                                .reference(newReference())
                                .sponsorship(pkg)
                                .packageName(pkg.getName())
                                .packageType(pkg.getType().name())
                                .amount(amount)
                                .amountPaid(paid)
                                .currency("ETB")
                                .company(org.getName())
                                .contactName(org.getName())
                                .email(c.getEmail() == null ? "" : c.getEmail().trim())
                                .phone(c.getPhones().isEmpty() ? null : c.getPhones().get(0))
                                .locale("en")
                                .status(status)
                                .adminNotes(
                                        "Loaded from the confirmed sponsors list. Agreed with the"
                                                + " organizer directly; automatic reminders are off.")
                                .source(SOURCE)
                                .reminderCount(REMINDERS_OFF)
                                .paymentReminderCount(REMINDERS_OFF)
                                .statusChangedAt(now)
                                .agreementSentAt(
                                        status.ordinal() >= Status.AGREEMENT_SENT.ordinal()
                                                ? now
                                                : null)
                                .signedAt(status.ordinal() >= Status.SIGNED.ordinal() ? now : null)
                                .paidAt(status == Status.PAID ? now : null)
                                .organization(org)
                                .build());
        if (!r.getEmail().isBlank()) linker.linkLead(r);
        r = reservations.save(r);
        // Files the application for the package (pending until paid in full, then granted).
        applications.sync(r);
        return r;
    }

    /**
     * Gives the reservation the booths the organizer chose. A booth another reservation still holds
     * is left alone and reported, so running the load again after it is freed allocates it.
     * Exceeding what the package would carry online is allowed and reported.
     */
    private List<String> allocateBooths(Company c, SponsorshipReservation r, List<String> notes) {
        if (c.getBooths().isEmpty()) return List.of();
        List<String> codes =
                c.getBooths().stream().map(s -> s.trim().toUpperCase(Locale.ROOT)).toList();
        List<Booth> wanted = booths.findByCodeInIgnoreCase(codes);
        if (wanted.size() != codes.size()) {
            List<String> known = wanted.stream().map(Booth::getCode).toList();
            notes.add(
                    "Booth(s) "
                            + codes.stream().filter(k -> !known.contains(k)).toList()
                            + " NOT allocated: no such booth on the floor plan");
        }
        int carried = BoothService.boothsForPackage(r.getPackageType());
        if (codes.size() > carried) {
            notes.add(
                    codes.size()
                            + " booths allocated; the "
                            + r.getPackageType()
                            + " package carries "
                            + carried);
        }
        BigDecimal worth = BigDecimal.ZERO;
        List<Booth> allocated = new ArrayList<>();
        for (Booth b : wanted) {
            boolean mine =
                    b.getReservation() != null && b.getReservation().getId().equals(r.getId());
            if (!mine && b.getStatus() != Booth.Status.AVAILABLE) {
                notes.add(
                        "Booth "
                                + b.getCode()
                                + " NOT allocated: it is "
                                + b.getStatus().name().toLowerCase(Locale.ROOT)
                                + (b.getReservation() == null
                                        ? ""
                                        : " by " + b.getReservation().getReference())
                                + ". Free it and run the load again.");
                continue;
            }
            allocated.add(b);
            if (!BoothService.allowedTypesFor(r.getPackageType()).contains(b.getBoothType())) {
                notes.add(
                        "Booth "
                                + b.getCode()
                                + " is a "
                                + b.getBoothType().name().toLowerCase(Locale.ROOT)
                                + " booth, outside the "
                                + r.getPackageType()
                                + " package");
            }
            worth = worth.add(b.getPriceEtb() == null ? BigDecimal.ZERO : b.getPriceEtb());
            b.setReservation(r);
            b.setStatus(r.getStatus() == Status.PAID ? Booth.Status.SOLD : Booth.Status.HELD);
            // An organizer allocation does not lapse the way an unpaid online hold does.
            b.setHoldExpiresAt(null);
            b.setNotes("Allocated by the organizer (confirmed sponsors list)");
        }
        if (r.getAmount() != null && worth.compareTo(r.getAmount()) > 0) {
            notes.add(
                    "Booths are listed at "
                            + worth.toBigInteger()
                            + " ETB, above the package price of "
                            + r.getAmount().toBigInteger()
                            + " ETB");
        }
        booths.saveAll(allocated);
        return allocated.stream().map(Booth::getCode).sorted().toList();
    }

    private String slug(String title, String key) {
        String base =
                title.toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-")
                        .replaceAll("(^-|-$)", "");
        if (base.length() > 80) base = base.substring(0, 80);
        return base + "-" + key;
    }

    private String newReference() {
        for (int i = 0; i < 20; i++) {
            StringBuilder sb = new StringBuilder("RSV-");
            for (int k = 0; k < 6; k++)
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            if (!reservations.existsByReferenceIgnoreCase(sb.toString())) return sb.toString();
        }
        throw new IllegalStateException("Could not allocate a reservation reference");
    }

    private static void require(String value, String what) {
        if (value == null || value.isBlank()) {
            throw new BusinessException("The confirmed sponsors file is missing the " + what);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
