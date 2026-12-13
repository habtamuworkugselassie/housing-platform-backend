package com.housingplatform.admin.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.*;
import com.housingplatform.admin.service.ConfirmedSponsorSeedService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link ConfirmedSponsorSeedService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConfirmedSponsorSeedServiceImpl implements ConfirmedSponsorSeedService {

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
    private final com.housingplatform.identity.repository.SponsorshipApplicationRepository
            applicationRepository;
    private final ObjectMapper json = new ObjectMapper();

    // ---------------------------------------------------------------- loading

    @Override
    public SeedFile read() {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return json.readValue(in, SeedFile.class);
        } catch (IOException e) {
            throw new BusinessException("The confirmed sponsors file could not be read");
        }
    }

    @Override
    @Transactional
    public Report apply() {
        return apply(read());
    }

    @Override
    @Transactional
    public Report apply(boolean approve) {
        return apply(read(), approve);
    }

    @Override
    @Transactional
    public Report apply(SeedFile file) {
        return apply(file, false);
    }

    @Override
    public SeedFile readExcel(InputStream in) {
        return ConfirmedSponsorExcel.read(in);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] template() {
        List<String> slugs = new ArrayList<>();
        collectSlugs(categories.tree(false), slugs);
        return ConfirmedSponsorExcel.write(read(), slugs);
    }

    @Override
    @Transactional
    public Report apply(SeedFile file, boolean approve) {
        categories.seedIfMissing();
        List<CompanyReport> details = new ArrayList<>();
        int created = 0;
        for (Company c : file.getCompanies()) {
            List<String> notes = new ArrayList<>();
            if (!c.isSeed()) {
                notes.add("Not loaded: the company on the list could not be identified yet");
                details.add(
                        new CompanyReport(
                                c.getKey(),
                                c.getName(),
                                "skipped",
                                0,
                                0,
                                null,
                                List.of(),
                                notes,
                                null,
                                null,
                                List.of()));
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
            if (approve) approve(org, notes);

            int addedBuildings = addBuildings(c, org, notes);
            int addedListings = addListings(c, org, notes);
            SponsorshipReservation r =
                    c.getSponsorTier() == null ? null : reservation(c, org, notes);
            List<BlockedBooth> blocked = new ArrayList<>();
            List<String> held = r == null ? List.of() : allocateBooths(c, r, notes, blocked);
            details.add(
                    new CompanyReport(
                            c.getKey(),
                            org.getName(),
                            existing.isPresent() ? "existing" : "created",
                            addedBuildings,
                            addedListings,
                            r == null ? null : r.getReference(),
                            held,
                            notes,
                            r == null ? null : r.getAmount(),
                            r == null ? null : applicationStatus(r, notes),
                            blocked));
        }
        log.info(
                "Confirmed sponsors loaded: {} companies, {} organizations created",
                details.size(),
                created);
        return new Report(details.size(), created, details);
    }

    @Override
    @Transactional(readOnly = true)
    public SeedStatus status() {
        List<CompanyStatus> out = new ArrayList<>();
        int loaded = 0;
        for (Company c : read().getCompanies()) {
            Optional<Organization> org =
                    c.isSeed() && c.getName() != null ? find(c) : Optional.empty();
            Optional<SponsorshipReservation> r =
                    org.flatMap(
                            o ->
                                    reservations
                                            .findByOrganizationIdOrderByCreatedAtDesc(o.getId())
                                            .stream()
                                            .filter(x -> x.getStatus().open())
                                            .findFirst());
            if (org.isPresent()) loaded++;
            out.add(
                    new CompanyStatus(
                            c.getKey(),
                            c.getName(),
                            c.isSeed(),
                            org.isPresent(),
                            org.map(o -> o.getStatus().name()).orElse(null),
                            c.getSponsorTier() == null ? null : c.getSponsorTier().name(),
                            r.map(SponsorshipReservation::getReference).orElse(null),
                            r.map(x -> x.getStatus().name()).orElse(null),
                            r.map(
                                            x ->
                                                    booths.findByReservationId(x.getId()).stream()
                                                            .map(Booth::getCode)
                                                            .sorted()
                                                            .toList())
                                    .orElse(List.of()),
                            r.map(SponsorshipReservation::getAmount).orElse(null),
                            r.map(SponsorshipReservation::getAmountPaid).orElse(null),
                            r.flatMap(this::application)
                                    .map(a -> a.getStatus().name())
                                    .orElse(null)));
        }
        return new SeedStatus(out.size(), loaded, out);
    }

    private static void collectSlugs(
            List<com.housingplatform.market.dto.MarketDtos.CategoryResponse> nodes,
            List<String> out) {
        if (nodes == null) return;
        for (var n : nodes) {
            out.add(n.getSlug());
            collectSlugs(n.getChildren(), out);
        }
    }

    private void approve(Organization org, List<String> notes) {
        Organization.OrganizationStatus st = org.getStatus();
        if (st == Organization.OrganizationStatus.APPROVED) return;
        if (st == Organization.OrganizationStatus.PENDING_APPROVAL
                || st == Organization.OrganizationStatus.SPONSORSHIP_PENDING) {
            org.setStatus(Organization.OrganizationStatus.APPROVED);
            organizations.save(org);
            notes.add(
                    "Approved (was " + st.name().toLowerCase(Locale.ROOT).replace('_', ' ') + ")");
        } else {
            notes.add(
                    "Not approved: the organization is "
                            + st.name().toLowerCase(Locale.ROOT)
                            + "; change that on the Organizations page first");
        }
    }

    /** The amount entered on the list when there is one, else the price of the tier's package. */
    private static BigDecimal agreedAmount(Company c, Sponsorship pkg) {
        if (c.getAmount() != null) {
            if (c.getAmount().signum() < 0) {
                throw new BusinessException("The amount of " + c.getKey() + " cannot be negative");
            }
            return c.getAmount();
        }
        return pkg.getBasePrice() == null ? BigDecimal.ZERO : pkg.getBasePrice();
    }

    private Optional<Sponsorship> tierPackage(Company c) {
        return sponsorships.findAll().stream()
                .filter(s -> s.getType() == c.getSponsorTier())
                .filter(s -> s.getStatus() == Sponsorship.SponsorshipStatus.ACTIVE)
                .filter(s -> s.getPartnerRole() == Sponsorship.PartnerRole.SPONSOR)
                .findFirst();
    }

    /** The application that follows the reservation; a note says so when there is none. */
    private String applicationStatus(SponsorshipReservation r, List<String> notes) {
        Optional<SponsorshipApplication> app = application(r);
        if (app.isEmpty()) {
            notes.add(
                    "No sponsorship application could be filed for reservation "
                            + r.getReference());
            return null;
        }
        return app.get().getStatus().name();
    }

    private Optional<SponsorshipApplication> application(SponsorshipReservation r) {
        if (r.getOrganization() == null) return Optional.empty();
        List<SponsorshipApplication> all =
                applicationRepository.findByOrganizationIdOrderByCreatedAtDesc(
                        r.getOrganization().getId());
        return all.stream()
                .filter(a -> r.getId().equals(a.getReservationId()))
                .findFirst()
                .or(() -> all.stream().findFirst());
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
        if (open.isPresent()) {
            SponsorshipReservation r = open.get();
            // A reservation this load created follows the tier's package price; one the company
            // made itself is theirs and is only reported.
            Optional<Sponsorship> tier = tierPackage(c);
            if (tier.isPresent() && (c.getAmount() != null || tier.get().getBasePrice() != null)) {
                BigDecimal price = agreedAmount(c, tier.get());
                boolean differs = r.getAmount() == null || r.getAmount().compareTo(price) != 0;
                if (differs && SOURCE.equals(r.getSource())) {
                    r.setSponsorship(tier.get());
                    r.setPackageName(tier.get().getName());
                    r.setPackageType(tier.get().getType().name());
                    r.setAmount(price);
                    r = reservations.save(r);
                    notes.add(
                            "Reservation amount set to the "
                                    + c.getSponsorTier()
                                    + " package price");
                } else if (differs) {
                    notes.add(
                            "The company's own reservation "
                                    + r.getReference()
                                    + " is for "
                                    + (r.getAmount() == null
                                            ? "no amount"
                                            : r.getAmount().toBigInteger() + " ETB")
                                    + ", not the "
                                    + (c.getAmount() != null
                                            ? "amount on the list of "
                                            : c.getSponsorTier() + " package price of ")
                                    + price.toBigInteger()
                                    + " ETB; it was left as it is");
                }
            }
            // Makes sure the application that follows the reservation exists.
            applications.sync(r);
            return r;
        }

        Sponsorship pkg =
                tierPackage(c)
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
        BigDecimal amount = agreedAmount(c, pkg);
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
    private List<String> allocateBooths(
            Company c, SponsorshipReservation r, List<String> notes, List<BlockedBooth> blocked) {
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
                blocked.add(
                        new BlockedBooth(
                                b.getCode(),
                                b.getStatus().name(),
                                b.getReservation() == null
                                        ? null
                                        : b.getReservation().getReference(),
                                b.getReservation() == null
                                        ? null
                                        : b.getReservation().getCompany()));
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
