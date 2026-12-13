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
import com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.ReservationApplicationSync;
import com.housingplatform.reservation.service.ReservationOrganizationLinker;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.util.CompanyNames;
import com.housingplatform.shared.util.PhoneNumberNormalizer;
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
    private final BoothService boothService;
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
            Optional<Match> match = find(c, notes);
            if (match.isPresent() && match.get().org() == null) {
                // Ambiguous: the note says which organizations it could be.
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
            Optional<Organization> existing = match.map(Match::org);
            Organization org = existing.orElseGet(() -> createOrganization(c));
            if (existing.isEmpty()) {
                created++;
            } else {
                String how = match.get().how();
                if (!how.equals("key") && !how.equals("name")) {
                    notes.add("Matched to the existing organization by " + how);
                }
                update(c, org, notes);
            }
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
                    c.isSeed() && c.getName() != null
                            ? find(c, null).map(Match::org)
                            : Optional.empty();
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

    /**
     * A reservation this load created follows the list when its status or payment changes there.
     */
    private SponsorshipReservation followList(
            Company c, SponsorshipReservation r, List<String> notes) {
        List<String> changed = new ArrayList<>();
        if (c.getReservationStatus() != null && !c.getReservationStatus().isBlank()) {
            Status wanted =
                    Status.valueOf(c.getReservationStatus().trim().toUpperCase(Locale.ROOT));
            if (wanted == Status.CANCELLED) {
                throw new BusinessException("A confirmed sponsor cannot be loaded as cancelled");
            }
            if (wanted != r.getStatus()) {
                LocalDateTime now = LocalDateTime.now();
                r.setStatus(wanted);
                r.setStatusChangedAt(now);
                if (wanted.ordinal() >= Status.AGREEMENT_SENT.ordinal()
                        && r.getAgreementSentAt() == null) {
                    r.setAgreementSentAt(now);
                }
                if (wanted.ordinal() >= Status.SIGNED.ordinal() && r.getSignedAt() == null) {
                    r.setSignedAt(now);
                }
                if (wanted == Status.PAID && r.getPaidAt() == null) r.setPaidAt(now);
                changed.add("status " + wanted);
            }
        }
        BigDecimal paid = r.getStatus() == Status.PAID ? r.getAmount() : c.getAmountPaid();
        if (paid != null && (r.getAmountPaid() == null || paid.compareTo(r.getAmountPaid()) != 0)) {
            r.setAmountPaid(paid);
            changed.add("amount paid " + paid.toBigInteger() + " ETB");
        }
        if (changed.isEmpty()) return r;
        notes.add("Reservation updated: " + String.join(", ", changed));
        return reservations.save(r);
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

    /** How a company on the list was recognised among the organizations already there. */
    private record Match(Organization org, String how) {}

    /**
     * Finds the company on the platform. A list typed by hand misspells names, so beyond the seed
     * key the search goes by contact (the same email or website) and by a name that is the same
     * once case, punctuation, the legal form and a typing mistake are allowed for. Two equally
     * likely candidates are never guessed between: the row is reported instead.
     */
    private Optional<Match> find(Company c, List<String> notes) {
        Optional<Organization> byKey =
                organizations.findByRegistrationNumber(REG_PREFIX + c.getKey());
        if (byKey.isPresent()) return byKey.map(o -> new Match(o, "key"));
        List<Organization> real =
                organizations.findAll().stream().filter(o -> !o.isSample()).toList();

        String email = c.getEmail() == null ? "" : c.getEmail().trim().toLowerCase(Locale.ROOT);
        String host = host(c.getWebsite());
        List<Organization> byContact =
                real.stream()
                        .filter(o -> o.getContact() != null)
                        .filter(
                                o ->
                                        (!email.isEmpty()
                                                        && email.equalsIgnoreCase(
                                                                String.valueOf(
                                                                                o.getContact()
                                                                                        .getEmail())
                                                                        .trim()))
                                                || (!host.isEmpty()
                                                        && host.equals(
                                                                host(o.getContact().getWebsite()))))
                        .toList();
        if (byContact.size() == 1)
            return Optional.of(new Match(byContact.get(0), "same email or website"));

        double best = 0;
        List<Organization> top = new ArrayList<>();
        for (Organization o : real) {
            double sim = CompanyNames.similarity(c.getName(), o.getName());
            if (sim < CompanyNames.SAME) continue;
            if (sim > best + 0.02) {
                best = sim;
                top.clear();
                top.add(o);
            } else if (sim >= best - 0.02) {
                top.add(o);
                best = Math.max(best, sim);
            }
        }
        if (top.size() == 1) {
            Organization o = top.get(0);
            return Optional.of(
                    new Match(
                            o,
                            o.getName().trim().equalsIgnoreCase(c.getName().trim())
                                    ? "name"
                                    : "similar name \""
                                            + o.getName()
                                            + "\" ("
                                            + Math.round(best * 100)
                                            + "%)"));
        }
        if (top.size() > 1 && notes != null) {
            notes.add(
                    "Several organizations look like \""
                            + c.getName()
                            + "\": "
                            + top.stream().map(Organization::getName).toList()
                            + ". None was chosen; set the key or the exact name and load again.");
        }
        return top.size() > 1 ? Optional.of(new Match(null, "ambiguous")) : Optional.empty();
    }

    private static String host(String url) {
        if (url == null || url.isBlank()) return "";
        return url.trim()
                .toLowerCase(Locale.ROOT)
                .replaceFirst("^https?://", "")
                .replaceFirst("^www\\.", "")
                .replaceFirst("[/?#].*$", "");
    }

    /**
     * Brings an organization already on the platform up to the list: a value on the list replaces
     * the stored one, an empty cell changes nothing, and the name is kept (the list is where the
     * typing mistakes are). Each change is noted.
     */
    private void update(Company c, Organization o, List<String> notes) {
        List<String> changed = new ArrayList<>();
        if (c.getType() != null && c.getType() != o.getType()) {
            o.setType(c.getType());
            changed.add("type");
        }
        if (differs(c.getDescription(), o.getDescription())) {
            o.setDescription(c.getDescription().trim());
            changed.add("description");
        }
        if (differs(c.getAddress(), o.getAddress())) {
            o.setAddress(c.getAddress().trim());
            changed.add("address");
        }
        if (differs(c.getCity(), o.getCity())) {
            o.setCity(c.getCity().trim());
            changed.add("city");
        }
        if (differs(c.getCountry(), o.getCountry())) {
            o.setCountry(c.getCountry().trim());
            changed.add("country");
        }
        if (c.getOrganizationStatus() != null
                && c.getOrganizationStatus() != o.getStatus()
                && c.getOrganizationStatus() == Organization.OrganizationStatus.APPROVED
                && (o.getStatus() == Organization.OrganizationStatus.PENDING_APPROVAL
                        || o.getStatus() == Organization.OrganizationStatus.SPONSORSHIP_PENDING)) {
            o.setStatus(Organization.OrganizationStatus.APPROVED);
            changed.add("status (approved)");
        }
        OrganizationContact contact = o.getContact();
        if (contact == null) {
            contact = OrganizationContact.builder().organization(o).build();
            o.setContact(contact);
        }
        if (differs(c.getEmail(), contact.getEmail())) {
            contact.setEmail(c.getEmail().trim());
            changed.add("email");
        }
        if (differs(c.getWebsite(), contact.getWebsite())) {
            contact.setWebsite(c.getWebsite().trim());
            changed.add("website");
        }
        if (differs(c.getFacebookUrl(), contact.getFacebookUrl())) {
            contact.setFacebookUrl(c.getFacebookUrl().trim());
            changed.add("facebook");
        }
        if (differs(c.getInstagramUrl(), contact.getInstagramUrl())) {
            contact.setInstagramUrl(c.getInstagramUrl().trim());
            changed.add("instagram");
        }
        if (differs(c.getLinkedinUrl(), contact.getLinkedinUrl())) {
            contact.setLinkedinUrl(c.getLinkedinUrl().trim());
            changed.add("linkedin");
        }
        if (differs(c.getTwitterUrl(), contact.getTwitterUrl())) {
            contact.setTwitterUrl(c.getTwitterUrl().trim());
            changed.add("twitter");
        }
        if (differs(c.getYoutubeUrl(), contact.getYoutubeUrl())) {
            contact.setYoutubeUrl(c.getYoutubeUrl().trim());
            changed.add("youtube");
        }
        // Phones on the list that the organization does not have yet are added; none is removed.
        int added = 0;
        for (String raw : c.getPhones()) {
            String local = localNumber(raw, c.getKey());
            boolean has =
                    contact.getPhones().stream()
                            .anyMatch(
                                    p ->
                                            local.equals(
                                                    localNumber(
                                                            p.getCountryCode() + p.getNumber(),
                                                            c.getKey())));
            if (has) continue;
            OrganizationPhone p = new OrganizationPhone();
            p.setContact(contact);
            p.setCountryCode("+251");
            p.setNumber(local);
            p.setDisplayOrder(contact.getPhones().size());
            contact.getPhones().add(p);
            added++;
        }
        if (added > 0) changed.add(added + " phone(s)");
        if (!changed.isEmpty()) {
            organizations.save(o);
            notes.add("Updated: " + String.join(", ", changed));
        }
    }

    private static boolean differs(String fromList, String stored) {
        return fromList != null
                && !fromList.isBlank()
                && !fromList.trim().equals(stored == null ? "" : stored.trim());
    }

    /** The number after +251, however it was typed (0911…, 251 911…, +251-911…). */
    private static String localNumber(String raw, String key) {
        String e164 = PhoneNumberNormalizer.canonical(raw);
        if (e164 == null || !e164.startsWith("+251") || e164.length() < 12) {
            throw new BusinessException(
                    "Phone " + raw + " of " + key + " is not an Ethiopian number (+251…)");
        }
        return e164.substring(4);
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
            String local = localNumber(raw, c.getKey());
            OrganizationPhone p = new OrganizationPhone();
            p.setContact(contact);
            p.setCountryCode("+251");
            p.setNumber(local);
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
            Optional<Building> same =
                    mine.stream()
                            .filter(
                                    b ->
                                            b.getName().equalsIgnoreCase(p.getName().trim())
                                                    || CompanyNames.same(b.getName(), p.getName()))
                            .findFirst();
            if (same.isPresent()) {
                updateBuilding(same.get(), p, notes);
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

    /** A building already loaded follows the list; an empty value on the list changes nothing. */
    private void updateBuilding(Building b, Project p, List<String> notes) {
        List<String> changed = new ArrayList<>();
        if (differs(p.getDescription(), b.getDescription())) {
            b.setDescription(p.getDescription().trim());
            changed.add("description");
        }
        if (differs(p.getAddress(), b.getAddress())) {
            b.setAddress(p.getAddress().trim());
            changed.add("address");
        }
        if (differs(p.getCity(), b.getCity())) {
            b.setCity(p.getCity().trim());
            changed.add("city");
        }
        if (differs(p.getAmenities(), b.getAmenities())) {
            b.setAmenities(p.getAmenities().trim());
            changed.add("amenities");
        }
        if (p.getTotalFloors() != null && !p.getTotalFloors().equals(b.getTotalFloors())) {
            b.setTotalFloors(p.getTotalFloors());
            changed.add("floors");
        }
        if (p.getTotalUnits() != null && !p.getTotalUnits().equals(b.getTotalUnits())) {
            b.setTotalUnits(p.getTotalUnits());
            changed.add("units");
        }
        if (p.getBuildingType() != null && p.getBuildingType() != b.getBuildingType()) {
            b.setBuildingType(p.getBuildingType());
            changed.add("type");
        }
        if (p.getStatus() != null && p.getStatus() != b.getStatus()) {
            b.setStatus(p.getStatus());
            changed.add("construction status");
        }
        if (changed.isEmpty()) return;
        buildings.save(b);
        notes.add("Building \"" + b.getName() + "\" updated: " + String.join(", ", changed));
    }

    private int addListings(Company c, Organization org, List<String> notes) {
        int n = 0;
        for (Offer offer : c.getOffers()) {
            require(offer.getTitle(), "offer title of " + c.getKey());
            String slug = slug(offer.getTitle(), c.getKey());
            if (listings.existsBySlug(slug)) {
                updateListing(slug, offer, org, notes);
                continue;
            }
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

    /**
     * An offer already loaded follows the list: its description and brand are brought up to date.
     */
    private void updateListing(String slug, Offer offer, Organization org, List<String> notes) {
        listings.findBySlug(slug)
                .filter(l -> l.getOrganization().getId().equals(org.getId()))
                .ifPresent(
                        l -> {
                            boolean changed = false;
                            if (differs(offer.getDescription(), l.getDescriptionEn())) {
                                l.setDescriptionEn(offer.getDescription().trim());
                                changed = true;
                            }
                            if (differs(offer.getBrand(), l.getBrand())) {
                                l.setBrand(offer.getBrand().trim());
                                changed = true;
                            }
                            if (changed) {
                                listings.save(l);
                                notes.add("Offer \"" + l.getTitle() + "\" updated");
                            }
                        });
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
            if (SOURCE.equals(r.getSource())) r = followList(c, r, notes);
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
        releaseDropped(r, codes, notes);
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

    /**
     * Booths the reservation holds that are no longer on the company's row go back to the floor
     * plan (the floor plan's own update does it). Only for a reservation this load created: one the
     * company made itself keeps its booths and the difference is reported. A row that names no
     * booths at all changes nothing.
     */
    private void releaseDropped(SponsorshipReservation r, List<String> listed, List<String> notes) {
        List<String> dropped =
                booths.findByReservationId(r.getId()).stream()
                        .map(Booth::getCode)
                        .filter(code -> !listed.contains(code.toUpperCase(Locale.ROOT)))
                        .sorted()
                        .toList();
        if (dropped.isEmpty()) return;
        if (!SOURCE.equals(r.getSource())) {
            notes.add(
                    "Booth(s) "
                            + dropped
                            + " are held by the company's own reservation "
                            + r.getReference()
                            + " but are not on the list; they were left as they are");
            return;
        }
        BoothUpdate free = new BoothUpdate();
        free.setStatus(Booth.Status.AVAILABLE.name());
        free.setNotes("");
        boothService.updateMany(dropped, free);
        notes.add("Booth(s) " + dropped + " released: no longer on the list");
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
