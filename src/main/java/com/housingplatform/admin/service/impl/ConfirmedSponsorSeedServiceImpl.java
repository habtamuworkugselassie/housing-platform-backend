package com.housingplatform.admin.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.*;
import com.housingplatform.admin.service.ConfirmedSponsorSeedService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationDocumentReviewStatus;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.dto.CreateOrganizationAccountRequest;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.media.repository.MediaAttachmentRepository;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.ExhibitorProvisioningService;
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
import java.util.UUID;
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
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.housingplatform.identity.service.OrganizationAccountService accounts;
    private final com.housingplatform.identity.service.SponsorshipService sponsorshipService;
    private final MediaAttachmentRepository media;
    private final com.housingplatform.media.service.MediaStorageService storage;
    private final PropertyRepository properties;
    private final org.springframework.cache.CacheManager caches;
    private final ObjectMapper json = new ObjectMapper();

    /** Password of the primary users this load creates; the organizer hands it to each company. */
    @org.springframework.beans.factory.annotation.Value(
            "${app.seed.default-password:Ethiobuildconnect@expo}")
    private String defaultPassword;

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
        SeedFile file = ConfirmedSponsorExcel.read(in);
        // A workbook carries text only. A company that is also on the built-in list keeps the
        // pictures and unit types bundled for it there.
        java.util.Map<String, Company> bundled = new java.util.HashMap<>();
        for (Company c : read().getCompanies()) bundled.put(c.getKey(), c);
        for (Company c : file.getCompanies()) {
            Company b = bundled.get(c.getKey());
            if (b == null) continue;
            if (c.getLogo() == null) c.setLogo(b.getLogo());
            if (c.getMedia().isEmpty()) c.setMedia(b.getMedia());
            if (c.getProperties().isEmpty()) c.setProperties(b.getProperties());
            for (Offer o : c.getOffers()) {
                if (!o.getImages().isEmpty()) continue;
                b.getOffers().stream()
                        .filter(x -> x.getTitle().equalsIgnoreCase(o.getTitle()))
                        .findFirst()
                        .ifPresent(x -> o.setImages(x.getImages()));
            }
        }
        return file;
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
            int[] images = {0};
            images[0] += attachBuildingImages(c, org, notes);
            int addedListings = addListings(c, org, notes, images);
            int addedProperties = addProperties(c, org, notes, images);
            attachOrganizationMedia(c, org, notes, images);
            SponsorshipReservation r =
                    c.getSponsorTier() == null ? null : reservation(c, org, notes);
            if (r != null) grant(c, org, r, notes);
            ensurePrimaryUser(c, org, notes);
            placeholderDocuments(org, notes);
            registrationNumbers(c, org, notes);
            List<BlockedBooth> blocked = new ArrayList<>();
            List<String> held = r == null ? List.of() : allocateBooths(c, r, notes, blocked);
            details.add(
                    new CompanyReport(
                            c.getKey(),
                            org.getName(),
                            existing.isPresent() ? "existing" : "created",
                            addedBuildings,
                            addedListings,
                            addedProperties,
                            images[0],
                            r == null ? null : r.getReference(),
                            held,
                            notes,
                            r == null ? null : r.getAmount(),
                            r == null ? null : applicationStatus(r, notes),
                            blocked));
        }
        // Directory, listing and property lists the site keeps in memory must show what was loaded.
        caches.getCacheNames()
                .forEach(
                        name ->
                                Optional.ofNullable(caches.getCache(name))
                                        .ifPresent(org.springframework.cache.Cache::clear));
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

    /**
     * A confirmed sponsor's application is approved, not left waiting: these companies agreed their
     * package with the organizer. The platform's own grant is used, so the sponsor appears wherever
     * granted sponsors do; the application keeps the agreed amount and its link to the reservation.
     * Granting publishes the organization, so one the list holds back as pending is put back.
     */
    /** Stands in for a price the company has not published; the database refuses zero. */
    private static final BigDecimal PLACEHOLDER_PRICE = BigDecimal.ONE;

    private void grant(Company c, Organization org, SponsorshipReservation r, List<String> notes) {
        if (r.getSponsorship() == null) return;
        Organization.OrganizationStatus before = org.getStatus();
        boolean already =
                application(r)
                        .filter(
                                a ->
                                        a.getStatus()
                                                == SponsorshipApplication.ApplicationStatus
                                                        .APPROVED)
                        .filter(a -> r.getSponsorship().getId().equals(a.getSponsorship().getId()))
                        .isPresent();
        try {
            // An application already waiting for this package (filed with the reservation, or by a
            // load made before applications were approved) is approved as it stands. Only when
            // there is none does the platform's grant file and approve a new one: asking it to
            // replace a waiting application makes it write a second waiting row first, which the
            // database's one-live-application-per-package rule refuses.
            Optional<SponsorshipApplication> waiting =
                    applicationRepository
                            .findByOrganizationIdOrderByCreatedAtDesc(org.getId())
                            .stream()
                            .filter(
                                    a ->
                                            a.getStatus()
                                                    == SponsorshipApplication.ApplicationStatus
                                                            .PENDING)
                            .filter(
                                    a ->
                                            a.getSponsorship() != null
                                                    && r.getSponsorship()
                                                            .getId()
                                                            .equals(a.getSponsorship().getId()))
                            .findFirst();
            UUID applicationId;
            if (already) {
                applicationId = application(r).map(SponsorshipApplication::getId).orElse(null);
            } else if (waiting.isPresent()) {
                SponsorshipApplication w = waiting.get();
                LocalDateTime now = LocalDateTime.now();
                if (w.getOrganizationVerifiedAt() == null) w.setOrganizationVerifiedAt(now);
                if (w.getUserVerifiedAt() == null) w.setUserVerifiedAt(now);
                applicationRepository.saveAndFlush(w);
                applicationId =
                        sponsorshipService
                                .approveApplication(
                                        w.getId(),
                                        "Reservation " + r.getReference() + " (confirmed sponsor)")
                                .getId();
            } else {
                applicationId =
                        sponsorshipService
                                .grantFromReservation(
                                        org.getId(),
                                        r.getSponsorship().getId(),
                                        "Reservation " + r.getReference() + " (confirmed sponsor)")
                                .getId();
            }
            if (applicationId != null) {
                applicationRepository
                        .findById(applicationId)
                        .ifPresent(
                                a -> {
                                    a.setAmount(r.getAmount());
                                    a.setReservationId(r.getId());
                                    applicationRepository.saveAndFlush(a);
                                });
            }
            if (!already) notes.add("Sponsorship application approved");
        } catch (RuntimeException e) {
            notes.add("Sponsorship application NOT approved: " + e.getMessage());
            return;
        }
        if (c.getOrganizationStatus() == Organization.OrganizationStatus.PENDING_APPROVAL
                && before == Organization.OrganizationStatus.PENDING_APPROVAL) {
            organizations
                    .findById(org.getId())
                    .ifPresent(
                            o -> {
                                o.setStatus(Organization.OrganizationStatus.PENDING_APPROVAL);
                                organizations.save(o);
                            });
            org.setStatus(Organization.OrganizationStatus.PENDING_APPROVAL);
        }
    }

    /**
     * Every listed company gets a login: its primary user, signing in with the company's email (or
     * its first phone number when the list has no email) and the default password, which the
     * organizer hands over. A company that already has a primary user keeps it, password included,
     * so loading again never resets anyone's password. No welcome email is sent.
     */
    private void ensurePrimaryUser(Company c, Organization org, List<String> notes) {
        Organization current = organizations.findById(org.getId()).orElse(org);
        if (current.getPrimaryContact() != null) return;
        String email = c.getEmail() == null || c.getEmail().isBlank() ? null : c.getEmail().trim();
        String phone = c.getPhones().isEmpty() ? null : c.getPhones().get(0);
        if (email == null && phone == null) {
            notes.add("No primary user created: the list has neither an email nor a phone number");
            return;
        }
        String[] name = ExhibitorProvisioningService.splitName(current.getName());
        CreateOrganizationAccountRequest request = new CreateOrganizationAccountRequest();
        request.setEmail(email);
        request.setPhoneNumber(phone);
        request.setPassword(defaultPassword);
        request.setFirstName(name[0]);
        request.setLastName(name[1]);
        request.setMakePrimaryContact(true);
        try {
            accounts.createAccount(current.getId(), request, false);
            notes.add(
                    "Primary user created: signs in with "
                            + (email != null ? email : phone)
                            + " and the default password");
        } catch (BusinessException e) {
            // Usually: the email or phone already belongs to an account. That account is not
            // touched.
            notes.add("No primary user created: " + e.getMessage());
        }
    }

    /** A page that says "placeholder, document not yet supplied"; bundled with the application. */
    static final String PLACEHOLDER_DOCUMENT = "/api/v1/public/seed-media/placeholder/document.png";

    static final String PLACEHOLDER_COMMENT =
            "Placeholder loaded with the confirmed sponsors list: replace it with the company's own"
                    + " document.";

    /**
     * The four verification documents of the company (business registration, licence, VAT and TIN)
     * are filled with a placeholder page and marked approved, so a confirmed sponsor is not held up
     * by paperwork it has not sent yet. A document the company already uploaded is never replaced,
     * and no registration number is invented: the numbers stay as they are.
     */
    private void placeholderDocuments(Organization org, List<String> notes) {
        Organization o = organizations.findById(org.getId()).orElse(org);
        boolean[] needed = {
            wantsPlaceholder(o.getBusinessRegistration()),
            wantsPlaceholder(o.getLicense()),
            wantsPlaceholder(o.getVatRegistration()),
            wantsPlaceholder(o.getTinRegistration())
        };
        if (!needed[0] && !needed[1] && !needed[2] && !needed[3]) return;
        // The placeholder page goes where the company's own upload of that document would go
        // (organizations/{id}/documents/{type}); one left by an earlier load is moved there too.
        java.util.function.Function<String, String> place =
                type ->
                        store(
                                MEDIA_RESOURCES + "placeholder/document.png",
                                "document.png",
                                "organizations/" + o.getId() + "/documents/" + type,
                                notes);
        int filled = 0;
        String url0 = needed[0] ? place.apply("BUSINESS_REGISTRATION") : null;
        if (url0 != null) {
            if (blank(o.getBusinessRegistration())) filled++;
            o.setBusinessRegistration(url0);
            o.setBusinessRegistrationReviewStatus(OrganizationDocumentReviewStatus.APPROVED);
            o.setBusinessRegistrationReviewComment(PLACEHOLDER_COMMENT);
        }
        String url1 = needed[1] ? place.apply("LICENSE") : null;
        if (url1 != null) {
            if (blank(o.getLicense())) filled++;
            o.setLicense(url1);
            o.setLicenseReviewStatus(OrganizationDocumentReviewStatus.APPROVED);
            o.setLicenseReviewComment(PLACEHOLDER_COMMENT);
        }
        String url2 = needed[2] ? place.apply("VAT_REGISTRATION") : null;
        if (url2 != null) {
            if (blank(o.getVatRegistration())) filled++;
            o.setVatRegistration(url2);
            o.setVatRegistrationReviewStatus(OrganizationDocumentReviewStatus.APPROVED);
            o.setVatRegistrationReviewComment(PLACEHOLDER_COMMENT);
        }
        String url3 = needed[3] ? place.apply("TIN_REGISTRATION") : null;
        if (url3 != null) {
            if (blank(o.getTinRegistration())) filled++;
            o.setTinRegistration(url3);
            o.setTinRegistrationReviewStatus(OrganizationDocumentReviewStatus.APPROVED);
            o.setTinRegistrationReviewComment(PLACEHOLDER_COMMENT);
        }
        organizations.save(o);
        if (filled > 0) notes.add(filled + " placeholder document(s) added and marked approved");
    }

    /** What stands in for a registration number the company has not given yet. */
    static final String PLACEHOLDER_NUMBER = "PENDING (confirmed sponsor)";

    /**
     * The four registration numbers that go with the four documents. A number on the list is used;
     * one the company has not given is filled with a marked placeholder, so that a confirmed
     * sponsor is shown as fully verified (documents and numbers) rather than half. A number the
     * organization already has is kept unless the list gives a real one.
     */
    private void registrationNumbers(Company c, Organization org, List<String> notes) {
        Organization o = organizations.findById(org.getId()).orElse(org);
        int[] placeholders = {0};
        boolean changed =
                number(
                                c.getBusinessRegistrationNumber(),
                                o.getBusinessRegistrationNumber(),
                                o::setBusinessRegistrationNumber,
                                placeholders)
                        | number(
                                c.getLicenseNumber(),
                                o.getLicenseNumber(),
                                o::setLicenseNumber,
                                placeholders)
                        | number(c.getVatNumber(), o.getVatNumber(), o::setVatNumber, placeholders)
                        | number(c.getTinNumber(), o.getTinNumber(), o::setTinNumber, placeholders);
        if (!changed) return;
        organizations.save(o);
        if (placeholders[0] > 0)
            notes.add(
                    placeholders[0]
                            + " registration number(s) filled with a placeholder: replace them"
                            + " with the company's own");
    }

    private static boolean number(
            String listed,
            String current,
            java.util.function.Consumer<String> set,
            int[] placeholders) {
        if (!blank(listed)) {
            if (listed.trim().equals(current)) return false;
            set.accept(listed.trim());
            return true;
        }
        if (!blank(current)) return false;
        set.accept(PLACEHOLDER_NUMBER);
        placeholders[0]++;
        return true;
    }

    /** Empty, or still pointing at the placeholder inside the application from an earlier load. */
    private static boolean wantsPlaceholder(String v) {
        return blank(v) || PLACEHOLDER_DOCUMENT.equals(v);
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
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

    private int addListings(Company c, Organization org, List<String> notes, int[] images) {
        int n = 0;
        for (Offer offer : c.getOffers()) {
            require(offer.getTitle(), "offer title of " + c.getKey());
            String slug = slug(offer.getTitle(), c.getKey());
            if (listings.existsBySlug(slug)) {
                updateListing(slug, offer, org, notes);
                listings.findBySlug(slug)
                        .filter(l -> l.getOrganization().getId().equals(org.getId()))
                        .ifPresent(l -> images[0] += attachListingImages(c, offer, l, notes));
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
            MarketListing created =
                    listings.save(
                            MarketListing.builder()
                                    .organization(org)
                                    .category(category)
                                    .kind(category.getKind())
                                    .title(offer.getTitle().trim())
                                    .slug(slug)
                                    .descriptionEn(blankToNull(offer.getDescription()))
                                    // No price is published by these companies: buyers ask for a
                                    // quote.
                                    .priceModel(MarketListing.PriceModel.ON_REQUEST)
                                    .currency("ETB")
                                    .unit(category.getBaseUnit())
                                    .brand(blankToNull(offer.getBrand()))
                                    .status(MarketListing.Status.PUBLISHED)
                                    .publishedAt(LocalDateTime.now())
                                    .build());
            images[0] += attachListingImages(c, offer, created, notes);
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

    // ---------------------------------------------------------------- pictures and properties

    /** Where the bundled pictures are served from; see {@code PublicSeedMediaController}. */
    static final String MEDIA_URL = "/api/v1/public/seed-media/";

    static final String MEDIA_RESOURCES = "seed/media/";

    /** The URL of a bundled picture, or null (with a note) when the file is not in the build. */
    private String mediaUrl(Company c, Image image, List<String> notes) {
        if (image == null || image.getFile() == null || image.getFile().isBlank()) return null;
        String file = image.getFile().trim();
        if (!file.matches("[A-Za-z0-9][A-Za-z0-9._-]*\\.(?i:png|jpe?g|webp)")
                || !c.getKey().matches("[a-z0-9-]+")) {
            notes.add(
                    "Picture \""
                            + file
                            + "\" not loaded: it must be a plain .png, .jpg or .webp file name");
            return null;
        }
        if (!new ClassPathResource(MEDIA_RESOURCES + c.getKey() + "/" + file).exists()) {
            notes.add(
                    "Picture \""
                            + file
                            + "\" not loaded: the file is not bundled with the application");
            return null;
        }
        return MEDIA_URL + c.getKey() + "/" + file;
    }

    /**
     * Copies a bundled file into the uploads directory through the platform's own storage, so it
     * sits where every uploaded picture sits (/api/v1/uploads/{folder}/{random name}) and is served
     * the same way. Returns null, with a note, when it cannot be written.
     */
    private String store(String resource, String fileName, String folder, List<String> notes) {
        try (java.io.InputStream in = new ClassPathResource(resource).getInputStream()) {
            return storage.save(
                    new BundledFile(fileName, contentType(fileName), in.readAllBytes()), folder);
        } catch (java.io.IOException | RuntimeException e) {
            notes.add("Picture \"" + fileName + "\" not loaded: " + e.getMessage());
            return null;
        }
    }

    private String store(Company c, Image image, String folder, List<String> notes) {
        String file = image.getFile().trim();
        return store(MEDIA_RESOURCES + c.getKey() + "/" + file, file, folder, notes);
    }

    /** The attachment that already holds this picture: same file name, or its first address. */
    private static Optional<MediaAttachment> attached(
            List<MediaAttachment> have, Image image, String firstUrl) {
        String file = image.getFile().trim();
        return have.stream()
                .filter(m -> firstUrl.equals(m.getImageUrl()) || file.equals(m.getFileName()))
                .findFirst();
    }

    /**
     * A picture attached by an earlier load pointed into the application itself; it is copied to
     * the uploads directory and the attachment follows. Returns true when it was moved.
     */
    private boolean relocate(
            MediaAttachment m, Company c, Image image, String folder, List<String> notes) {
        if (m.getImageUrl() == null || !m.getImageUrl().startsWith(MEDIA_URL)) return false;
        String url = store(c, image, folder, notes);
        if (url == null) return false;
        m.setImageUrl(url);
        media.save(m);
        return true;
    }

    /** A bundled file in the shape the storage service takes uploads in. */
    private record BundledFile(String name, String type, byte[] bytes)
            implements org.springframework.web.multipart.MultipartFile {
        @Override
        public String getName() {
            return "file";
        }

        @Override
        public String getOriginalFilename() {
            return name;
        }

        @Override
        public String getContentType() {
            return type;
        }

        @Override
        public boolean isEmpty() {
            return bytes.length == 0;
        }

        @Override
        public long getSize() {
            return bytes.length;
        }

        @Override
        public byte[] getBytes() {
            return bytes;
        }

        @Override
        public java.io.InputStream getInputStream() {
            return new java.io.ByteArrayInputStream(bytes);
        }

        @Override
        public void transferTo(java.io.File dest) throws java.io.IOException {
            java.nio.file.Files.write(dest.toPath(), bytes);
        }
    }

    private static String contentType(String file) {
        String f = file.toLowerCase(Locale.ROOT);
        if (f.endsWith(".png")) return "image/png";
        if (f.endsWith(".webp")) return "image/webp";
        return "image/jpeg";
    }

    private MediaAttachment.MediaAttachmentBuilder<?, ?> picture(
            String url, Image image, MediaAttachment.MediaKind kind, int order, boolean primary) {
        return MediaAttachment.builder()
                .imageUrl(url)
                .contentType(contentType(image.getFile()))
                .fileName(image.getFile().trim())
                .caption(blankToNull(image.getCaption()))
                .displayOrder(order)
                .isPrimary(primary)
                .mediaKind(kind)
                .reviewStatus(MediaAttachment.ReviewStatus.APPROVED);
    }

    /** The logo and the photos of the company; a picture already attached is not attached again. */
    private void attachOrganizationMedia(
            Company c, Organization org, List<String> notes, int[] images) {
        List<Image> wanted = new ArrayList<>();
        if (c.getLogo() != null) wanted.add(c.getLogo());
        wanted.addAll(c.getMedia());
        if (wanted.isEmpty()) return;
        List<MediaAttachment> have = media.findByOrganizationIdOrderByDisplayOrderAsc(org.getId());
        boolean hasLogo =
                have.stream().anyMatch(m -> m.getMediaKind() == MediaAttachment.MediaKind.LOGO);
        int order =
                have.stream()
                                .mapToInt(
                                        m -> m.getDisplayOrder() == null ? 0 : m.getDisplayOrder())
                                .max()
                                .orElse(-1)
                        + 1;
        int moved = 0;
        for (Image image : wanted) {
            boolean logo = image == c.getLogo();
            String first = mediaUrl(c, image, notes);
            if (first == null) continue;
            String folder = "organizations/" + org.getId();
            Optional<MediaAttachment> same = attached(have, image, first);
            if (same.isPresent()) {
                if (relocate(same.get(), c, image, folder, notes)) moved++;
                continue;
            }
            if (logo && hasLogo) {
                notes.add("Logo not replaced: the organization already has one");
                continue;
            }
            String url = store(c, image, folder, notes);
            if (url == null) continue;
            media.save(
                    picture(
                                    url,
                                    image,
                                    logo
                                            ? MediaAttachment.MediaKind.LOGO
                                            : MediaAttachment.MediaKind.IMAGE,
                                    order++,
                                    logo)
                            .organization(org)
                            .build());
            images[0]++;
        }
        if (moved > 0) notes.add(moved + " picture(s) moved to the uploads folder");
    }

    /**
     * Stores a new property. The properties table still carries the single-currency "price" column
     * of the first schema, mandatory there and unknown to the application, so a property saved the
     * usual way is refused by the database. The load writes the row itself and fills that column
     * with the ETB price; where the column does not exist it is simply left out.
     */
    private Property insertProperty(Property p) {
        UUID id = UUID.randomUUID();
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", id);
        row.put("title", p.getTitle());
        row.put("description", p.getDescription());
        row.put("type", p.getType().name());
        row.put("status", p.getStatus().name());
        row.put("verification_status", p.getVerificationStatus().name());
        row.put("price_etb", p.getPriceETB());
        row.put("address", p.getAddress());
        row.put("city", p.getCity());
        row.put("country", p.getCountry());
        row.put("bedrooms", p.getBedrooms());
        row.put("bathrooms", p.getBathrooms());
        row.put("area", p.getArea());
        row.put("floor_number", p.getFloorNumber());
        row.put("total_floors", p.getTotalFloors());
        row.put("real_estate_company_id", p.getRealEstateCompanyId());
        row.put("building_id", p.getBuilding() == null ? null : p.getBuilding().getId());
        row.put("construction_status", p.getConstructionStatus().name());
        row.put("construction_percentage", p.getConstructionPercentage());
        row.put("category", p.getCategory().name());
        row.put("is_fully_furnished", Boolean.FALSE);
        java.sql.Timestamp now = java.sql.Timestamp.valueOf(LocalDateTime.now());
        row.put("created_at", now);
        row.put("updated_at", now);
        row.put("version", 0L);
        Integer legacy =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.columns WHERE LOWER(table_name) ="
                                + " 'properties' AND LOWER(column_name) = 'price'",
                        Integer.class);
        // The old column is no longer read by anything: zero satisfies its not-null rule.
        if (legacy != null && legacy > 0) row.put("price", BigDecimal.ZERO);
        jdbc.update(
                "INSERT INTO properties ("
                        + String.join(", ", row.keySet())
                        + ") VALUES ("
                        + String.join(", ", java.util.Collections.nCopies(row.size(), "?"))
                        + ")",
                row.values().toArray());
        return properties.findById(id).orElseThrow();
    }

    private int attachListingImages(Company c, Offer offer, MarketListing l, List<String> notes) {
        if (offer.getImages().isEmpty()) return 0;
        List<MediaAttachment> have = media.findByListingIdOrderByDisplayOrderAsc(l.getId());
        int added = 0;
        for (Image image : offer.getImages()) {
            String first = mediaUrl(c, image, notes);
            if (first == null) continue;
            String folder = "listings/" + l.getId();
            Optional<MediaAttachment> same = attached(have, image, first);
            if (same.isPresent()) {
                relocate(same.get(), c, image, folder, notes);
                continue;
            }
            String url = store(c, image, folder, notes);
            if (url == null) continue;
            media.save(
                    picture(
                                    url,
                                    image,
                                    MediaAttachment.MediaKind.IMAGE,
                                    have.size() + added,
                                    have.isEmpty() && added == 0)
                            .listing(l)
                            .build());
            added++;
        }
        return added;
    }

    /**
     * Pictures of each project loaded as a building, stored in the uploads directory under
     * buildings/{id} like any upload. A picture already attached is not attached again.
     */
    private int attachBuildingImages(Company c, Organization org, List<String> notes) {
        int added = 0;
        List<Building> mine = buildings.findByRealEstateCompanyId(org.getId());
        for (Project p : c.getProjects()) {
            if (p.getImages().isEmpty() || p.getName() == null) continue;
            Optional<Building> building =
                    mine.stream()
                            .filter(
                                    b ->
                                            b.getName().equalsIgnoreCase(p.getName().trim())
                                                    || CompanyNames.same(b.getName(), p.getName()))
                            .findFirst();
            if (building.isEmpty()) continue;
            Building b = building.get();
            List<MediaAttachment> have = media.findByBuildingIdOrderByDisplayOrderAsc(b.getId());
            int here = 0;
            for (Image image : p.getImages()) {
                String first = mediaUrl(c, image, notes);
                if (first == null) continue;
                String folder = "buildings/" + b.getId();
                Optional<MediaAttachment> same = attached(have, image, first);
                if (same.isPresent()) {
                    relocate(same.get(), c, image, folder, notes);
                    continue;
                }
                String url = store(c, image, folder, notes);
                if (url == null) continue;
                media.save(
                        picture(
                                        url,
                                        image,
                                        MediaAttachment.MediaKind.IMAGE,
                                        have.size() + here,
                                        have.isEmpty() && here == 0)
                                .building(b)
                                .build());
                here++;
            }
            added += here;
        }
        return added;
    }

    /**
     * The unit types a real estate company sells, as properties. One already loaded (same title,
     * same company) follows the list; nothing the company does not publish is filled in.
     */
    private int addProperties(Company c, Organization org, List<String> notes, int[] images) {
        if (c.getProperties().isEmpty()) return 0;
        if (org.getType() != Organization.OrganizationType.REAL_ESTATE_COMPANY
                && org.getType() != Organization.OrganizationType.DEVELOPER) {
            notes.add("Properties not loaded: " + org.getType() + " is not a real estate company");
            return 0;
        }
        List<Property> mine = properties.findByRealEstateCompanyId(org.getId());
        List<Building> myBuildings = buildings.findByRealEstateCompanyId(org.getId());
        int n = 0;
        for (Unit u : c.getProperties()) {
            require(u.getTitle(), "property title of " + c.getKey());
            Optional<Property> existing =
                    mine.stream()
                            .filter(x -> x.getTitle().equalsIgnoreCase(u.getTitle().trim()))
                            .findFirst();
            boolean priced =
                    (u.getPriceEtb() != null && u.getPriceEtb().signum() > 0)
                            || existing.map(x -> x.getPriceETB() != null || x.getPriceUSD() != null)
                                    .orElse(false);
            if (!priced) {
                // No price is published. The database refuses zero (one of the two prices must
                // be above it), so the smallest amount stands in until the list carries the real
                // one; loading again with priceEtb replaces it.
                notes.add(
                        "Property \""
                                + u.getTitle()
                                + "\" loaded with a placeholder price of ETB "
                                + PLACEHOLDER_PRICE.toPlainString()
                                + ": the company publishes no price for it. Add priceEtb to the"
                                + " list and load again to replace it.");
            }
            if (existing.isEmpty() && (u.getType() == null || u.getConstructionStatus() == null)) {
                notes.add(
                        "Property \""
                                + u.getTitle()
                                + "\" not loaded: its type or construction status is not published");
                continue;
            }
            Property prop =
                    existing.orElseGet(
                            () ->
                                    Property.builder()
                                            .title(u.getTitle().trim())
                                            .status(Property.PropertyStatus.AVAILABLE)
                                            .verificationStatus(
                                                    Property.VerificationStatus.VERIFIED)
                                            .realEstateCompanyId(org.getId())
                                            .country("Ethiopia")
                                            .isFullyFurnished(false)
                                            .build());
            if (u.getType() != null) prop.setType(u.getType());
            if (u.getConstructionStatus() != null)
                prop.setConstructionStatus(u.getConstructionStatus());
            prop.setCategory(
                    u.getCategory() != null
                            ? u.getCategory()
                            : prop.getCategory() != null
                                    ? prop.getCategory()
                                    : Property.PropertyCategory.FOR_SALE);
            if (u.getDescription() != null && !u.getDescription().isBlank())
                prop.setDescription(u.getDescription().trim());
            if (u.getBedrooms() != null) prop.setBedrooms(u.getBedrooms());
            if (u.getBathrooms() != null) prop.setBathrooms(u.getBathrooms());
            if (u.getArea() != null) prop.setArea(u.getArea());
            if (u.getPriceEtb() != null && u.getPriceEtb().signum() > 0)
                prop.setPriceETB(u.getPriceEtb());
            else if (!priced) prop.setPriceETB(PLACEHOLDER_PRICE);
            if (u.getFloorNumber() != null) prop.setFloorNumber(u.getFloorNumber());
            if (u.getTotalFloors() != null) prop.setTotalFloors(u.getTotalFloors());
            if (u.getConstructionPercentage() != null)
                prop.setConstructionPercentage(u.getConstructionPercentage());
            if (u.getAddress() != null && !u.getAddress().isBlank())
                prop.setAddress(u.getAddress().trim());
            else if (prop.getAddress() == null) prop.setAddress(org.getAddress());
            prop.setCity(
                    u.getCity() != null && !u.getCity().isBlank()
                            ? u.getCity().trim()
                            : prop.getCity() == null ? "Addis Ababa" : prop.getCity());
            if (u.getProject() != null && !u.getProject().isBlank()) {
                myBuildings.stream()
                        .filter(
                                b ->
                                        b.getName().equalsIgnoreCase(u.getProject().trim())
                                                || CompanyNames.same(b.getName(), u.getProject()))
                        .findFirst()
                        .ifPresent(prop::setBuilding);
            }
            Property saved = existing.isPresent() ? properties.save(prop) : insertProperty(prop);
            if (existing.isEmpty()) {
                mine.add(saved);
                n++;
            }
            List<MediaAttachment> have =
                    media.findByPropertyIdOrderByDisplayOrderAsc(saved.getId());
            int added = 0;
            for (Image image : u.getImages()) {
                String first = mediaUrl(c, image, notes);
                if (first == null) continue;
                String folder = "properties/" + saved.getId();
                Optional<MediaAttachment> same = attached(have, image, first);
                if (same.isPresent()) {
                    relocate(same.get(), c, image, folder, notes);
                    continue;
                }
                String url = store(c, image, folder, notes);
                if (url == null) continue;
                media.save(
                        picture(
                                        url,
                                        image,
                                        MediaAttachment.MediaKind.IMAGE,
                                        have.size() + added,
                                        have.isEmpty() && added == 0)
                                .property(saved)
                                .build());
                added++;
            }
            images[0] += added;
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
