package com.housingplatform.reservation.service;

import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.dto.ReservationDtos;
import com.housingplatform.reservation.dto.ReservationDtos.AdminCreate;
import com.housingplatform.reservation.dto.ReservationDtos.AdminRow;
import com.housingplatform.reservation.dto.ReservationDtos.AdminUpdate;
import com.housingplatform.reservation.dto.ReservationDtos.BankAccount;
import com.housingplatform.reservation.dto.ReservationDtos.Confirmation;
import com.housingplatform.reservation.dto.ReservationDtos.Pipeline;
import com.housingplatform.reservation.dto.ReservationDtos.ReserveRequest;
import com.housingplatform.reservation.dto.ReservationDtos.StatusTotal;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.mail.MailLocale;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReservationService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SponsorshipReservationRepository repository;
    private final SponsorshipRepository sponsorships;
    private final ReservationMailService mail;
    private final BoothService boothService;
    private final org.springframework.beans.factory.ObjectProvider<ReservationPaymentService>
            paymentService;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final ReservationOrganizationLinker linker;
    private final com.housingplatform.exhibition.repository.ExhibitionInterestRepository interests;
    private final ReservationApplicationSync applications;

    @org.springframework.beans.factory.annotation.Value("${app.reservation.payment-due-days:10}")
    private int paymentDueDays = 10;

    @org.springframework.beans.factory.annotation.Value(
            "${app.reservation.payment-reminder-every-days:3}")
    private int paymentReminderEveryDays = 3;

    @org.springframework.beans.factory.annotation.Value("${app.reservation.payment-reminder-max:3}")
    private int paymentReminderMax = 3;

    @Transactional
    public Confirmation reserve(ReserveRequest r) {
        if (r.getWebsite() != null && !r.getWebsite().isBlank()) {
            log.info("Reservation honeypot tripped for {}", r.getEmail());
            return Confirmation.builder().reference("RSV-XXXXXX").status("REQUESTED").build();
        }
        if (r.getSponsorshipId() == null) throw new BusinessException("Please choose a package");
        Sponsorship pkg =
                sponsorships
                        .findById(r.getSponsorshipId())
                        .filter(s -> s.getStatus() == Sponsorship.SponsorshipStatus.ACTIVE)
                        .orElseThrow(
                                () -> new BusinessException("That package is no longer available"));

        SponsorshipReservation saved =
                repository.save(
                        SponsorshipReservation.builder()
                                .reference(newReference())
                                .sponsorship(pkg)
                                .packageName(pkg.getName())
                                .packageType(pkg.getType() != null ? pkg.getType().name() : null)
                                .amount(
                                        pkg.getBasePrice() == null
                                                ? BigDecimal.ZERO
                                                : pkg.getBasePrice())
                                .currency("ETB")
                                .company(r.getCompany().trim())
                                .contactName(r.getContactName().trim())
                                .email(r.getEmail().trim())
                                .phone(blankToNull(r.getPhone()))
                                .tin(blankToNull(r.getTin()))
                                .boothPreference(blankToNull(r.getBoothPreference()))
                                .message(blankToNull(r.getMessage()))
                                .locale(MailLocale.normalize(r.getLocale()))
                                .status(Status.REQUESTED)
                                .amountPaid(BigDecimal.ZERO)
                                .source(
                                        blankToNull(r.getSource()) == null
                                                ? "web"
                                                : r.getSource().trim())
                                .reminderCount(0)
                                .statusChangedAt(LocalDateTime.now())
                                .build());
        linker.link(saved, r.getOrganizationId());
        refuseSecondReservation(saved);
        linker.linkLead(saved);
        repository.save(saved);
        applications.sync(saved);
        List<String> held = List.of();
        if (r.getBoothCodes() != null && !r.getBoothCodes().isEmpty()) {
            held = boothService.hold(saved, r.getBoothCodes());
        }
        afterCommit(() -> mail.sendConfirmation(saved, true));
        return toConfirmation(saved, held);
    }

    /**
     * One organization, one open reservation. A second request from the same organization (or the
     * same contact email) is refused with the existing reference so the form offers to update it.
     */
    private void refuseSecondReservation(SponsorshipReservation fresh) {
        List<SponsorshipReservation> others =
                fresh.getOrganization() != null
                        ? repository.findByOrganizationIdOrderByCreatedAtDesc(
                                fresh.getOrganization().getId())
                        : List.of();
        if (others.stream()
                .noneMatch(o -> !o.getId().equals(fresh.getId()) && o.getStatus().open()))
            others = repository.findByEmailIgnoreCaseOrderByCreatedAtDesc(fresh.getEmail().trim());
        others.stream()
                .filter(o -> !o.getId().equals(fresh.getId()) && o.getStatus().open())
                .findFirst()
                .ifPresent(
                        o -> {
                            throw new ExistingReservationException(
                                    o, boothService.codesFor(o.getId()));
                        });
    }

    /** The open reservation behind a contact email, for the public form to load; empty if none. */
    @Transactional(readOnly = true)
    public java.util.Optional<com.housingplatform.reservation.dto.ReservationDtos.OpenReservation>
            openFor(String email) {
        if (email == null || !email.contains("@")) return java.util.Optional.empty();
        return repository.findByEmailIgnoreCaseOrderByCreatedAtDesc(email.trim()).stream()
                .filter(r -> r.getStatus().open())
                .findFirst()
                .map(
                        r ->
                                com.housingplatform.reservation.dto.ReservationDtos.OpenReservation
                                        .builder()
                                        .reference(r.getReference())
                                        .email(r.getEmail())
                                        .sponsorshipId(
                                                r.getSponsorship() != null
                                                        ? r.getSponsorship().getId()
                                                        : null)
                                        .packageName(r.getPackageName())
                                        .status(r.getStatus().name())
                                        .editable(
                                                r.getStatus() == Status.REQUESTED
                                                        || r.getStatus() == Status.AGREEMENT_SENT)
                                        .boothCodes(boothService.codesFor(r.getId()))
                                        .organizationId(
                                                r.getOrganization() != null
                                                        ? r.getOrganization().getId()
                                                        : null)
                                        .organizationName(
                                                r.getOrganization() != null
                                                        ? r.getOrganization().getName()
                                                        : null)
                                        .company(r.getCompany())
                                        .contactName(r.getContactName())
                                        .phone(r.getPhone())
                                        .tin(r.getTin())
                                        .boothPreference(r.getBoothPreference())
                                        .message(r.getMessage())
                                        .build());
    }

    /**
     * The sponsor changes their own open reservation (package, booths, contact details) from the
     * form, instead of creating a second one. Allowed until the agreement is signed; the
     * confirmation and the re-filled agreement go out again.
     */
    @Transactional
    public Confirmation updateOwn(String reference, String email, ReserveRequest r) {
        SponsorshipReservation existing =
                repository
                        .findByReferenceIgnoreCase(reference == null ? "" : reference.trim())
                        .filter(x -> email != null && email.trim().equalsIgnoreCase(x.getEmail()))
                        .orElseThrow(() -> new ResourceNotFoundException("Reservation", reference));
        if (existing.getStatus() != Status.REQUESTED
                && existing.getStatus() != Status.AGREEMENT_SENT)
            throw new BusinessException(
                    "Reservation "
                            + existing.getReference()
                            + " is already "
                            + existing.getStatus().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                            + "; please contact the team to change it");
        if (r.getSponsorshipId() != null
                && (existing.getSponsorship() == null
                        || !r.getSponsorshipId().equals(existing.getSponsorship().getId()))) {
            Sponsorship pkg =
                    sponsorships
                            .findById(r.getSponsorshipId())
                            .filter(s -> s.getStatus() == Sponsorship.SponsorshipStatus.ACTIVE)
                            .orElseThrow(
                                    () ->
                                            new BusinessException(
                                                    "That package is no longer available"));
            existing.setSponsorship(pkg);
            existing.setPackageName(pkg.getName());
            existing.setPackageType(pkg.getType() != null ? pkg.getType().name() : null);
            existing.setAmount(pkg.getBasePrice() == null ? BigDecimal.ZERO : pkg.getBasePrice());
        }
        if (r.getCompany() != null && !r.getCompany().isBlank())
            existing.setCompany(r.getCompany().trim());
        if (r.getContactName() != null && !r.getContactName().isBlank())
            existing.setContactName(r.getContactName().trim());
        if (r.getPhone() != null) existing.setPhone(blankToNull(r.getPhone()));
        if (r.getTin() != null) existing.setTin(blankToNull(r.getTin()));
        if (r.getBoothPreference() != null)
            existing.setBoothPreference(blankToNull(r.getBoothPreference()));
        if (r.getMessage() != null) existing.setMessage(blankToNull(r.getMessage()));
        if (r.getLocale() != null && !r.getLocale().isBlank())
            existing.setLocale(MailLocale.normalize(r.getLocale()));
        SponsorshipReservation saved = repository.save(existing);
        applications.sync(saved);
        List<String> held =
                r.getBoothCodes() != null
                        ? boothService.hold(saved, r.getBoothCodes())
                        : boothService.codesFor(saved.getId());
        afterCommit(() -> mail.sendConfirmation(saved, true));
        return toConfirmation(saved, held);
    }

    // ---------------------------------------------------------------- admin

    /** An admin enters a reservation taken by phone or in person. */
    @Transactional
    public AdminRow createManual(AdminCreate c, String by) {
        if (c.getSponsorshipId() == null) throw new BusinessException("Please choose a package");
        Sponsorship pkg =
                sponsorships
                        .findById(c.getSponsorshipId())
                        .orElseThrow(() -> new BusinessException("Unknown package"));
        Status status =
                c.getStatus() == null || c.getStatus().isBlank()
                        ? Status.REQUESTED
                        : Status.valueOf(c.getStatus().trim().toUpperCase(Locale.ROOT));
        BigDecimal amount =
                c.getAmount() != null && c.getAmount().signum() >= 0
                        ? c.getAmount()
                        : (pkg.getBasePrice() == null ? BigDecimal.ZERO : pkg.getBasePrice());
        BigDecimal paid =
                c.getAmountPaid() == null || c.getAmountPaid().signum() < 0
                        ? BigDecimal.ZERO
                        : c.getAmountPaid();
        LocalDateTime now = LocalDateTime.now();
        SponsorshipReservation saved =
                repository.save(
                        SponsorshipReservation.builder()
                                .reference(newReference())
                                .sponsorship(pkg)
                                .packageName(pkg.getName())
                                .packageType(pkg.getType() != null ? pkg.getType().name() : null)
                                .amount(amount)
                                .currency("ETB")
                                .company(c.getCompany().trim())
                                .contactName(c.getContactName().trim())
                                .email(c.getEmail().trim())
                                .phone(blankToNull(c.getPhone()))
                                .tin(blankToNull(c.getTin()))
                                .boothPreference(blankToNull(c.getBoothPreference()))
                                .message(blankToNull(c.getMessage()))
                                .locale(MailLocale.normalize(c.getLocale()))
                                .status(status)
                                .amountPaid(paid)
                                .adminNotes(blankToNull(c.getAdminNotes()))
                                .assignedTo(
                                        blankToNull(c.getAssignedTo()) == null
                                                ? by
                                                : c.getAssignedTo().trim())
                                .source("manual")
                                .reminderCount(0)
                                .statusChangedAt(now)
                                .agreementSentAt(
                                        status.ordinal() >= Status.AGREEMENT_SENT.ordinal()
                                                        && status != Status.CANCELLED
                                                ? now
                                                : null)
                                .signedAt(
                                        status == Status.SIGNED
                                                        || status == Status.DEPOSIT_PAID
                                                        || status == Status.PAID
                                                ? now
                                                : null)
                                .paidAt(status == Status.PAID ? now : null)
                                .paymentDueAt(
                                        status == Status.SIGNED || status == Status.DEPOSIT_PAID
                                                ? plusBusinessDays(now, paymentDueDays)
                                                : null)
                                .build());
        linker.link(saved, c.getOrganizationId());
        if (status != Status.CANCELLED) refuseSecondReservation(saved);
        linker.linkLead(saved);
        repository.save(saved);
        if (c.getBoothCodes() != null && !c.getBoothCodes().isEmpty()) {
            boothService.hold(saved, c.getBoothCodes());
            if (status == Status.PAID) boothService.sell(saved.getId());
        }
        applications.sync(saved);
        paid(saved);
        if (c.isSendEmail() && status != Status.CANCELLED) {
            afterCommit(() -> mail.sendConfirmation(saved, status == Status.REQUESTED, false));
        }
        return row(saved);
    }

    @Transactional(readOnly = true)
    public Page<AdminRow> search(String q, Status status, Pageable pageable) {
        Specification<SponsorshipReservation> spec = (root, query, cb) -> cb.conjunction();
        if (status != null)
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("company")), like),
                                            cb.like(cb.lower(root.get("contactName")), like),
                                            cb.like(cb.lower(root.get("email")), like),
                                            cb.like(cb.lower(root.get("reference")), like),
                                            cb.like(cb.lower(root.get("packageName")), like)));
        }
        Pageable sorted =
                pageable.getSort().isSorted()
                        ? pageable
                        : PageRequest.of(
                                pageable.getPageNumber(),
                                pageable.getPageSize(),
                                Sort.by(Sort.Direction.DESC, "createdAt"));
        return repository.findAll(spec, sorted).map(this::row);
    }

    private AdminRow row(SponsorshipReservation r) {
        return toRow(r, boothService.codesFor(r.getId()));
    }

    @Transactional(readOnly = true)
    public Pipeline pipeline() {
        Map<String, StatusTotal> by = new LinkedHashMap<>();
        for (Status s : Status.values())
            by.put(s.name(), new StatusTotal(0, BigDecimal.ZERO, BigDecimal.ZERO));
        long openCount = 0;
        BigDecimal openValue = BigDecimal.ZERO;
        BigDecimal paidValue = BigDecimal.ZERO;
        for (Object[] row : repository.totalsByStatus()) {
            Status s = (Status) row[0];
            long count = ((Number) row[1]).longValue();
            BigDecimal value = (BigDecimal) row[2];
            BigDecimal paid = (BigDecimal) row[3];
            by.put(s.name(), new StatusTotal(count, value, paid));
            if (s.open()) {
                openCount += count;
                openValue = openValue.add(value);
                paidValue = paidValue.add(paid);
            }
        }
        LocalDateTime now = LocalDateTime.now();
        long overdueCount = 0;
        BigDecimal overdueValue = BigDecimal.ZERO;
        for (SponsorshipReservation r :
                repository.findByStatusInAndPaymentDueAtBefore(
                        List.of(Status.SIGNED, Status.DEPOSIT_PAID), now)) {
            if (!r.overdue(now)) continue;
            overdueCount++;
            overdueValue = overdueValue.add(r.outstanding());
        }
        return Pipeline.builder()
                .openCount(openCount)
                .openValue(openValue)
                .paidValue(paidValue)
                .overdueCount(overdueCount)
                .overdueValue(overdueValue)
                .byStatus(by)
                .booths(boothService.counts())
                .build();
    }

    @Transactional
    public AdminRow update(UUID id, AdminUpdate u) {
        SponsorshipReservation r = load(id);
        Status before = r.getStatus();
        LocalDateTime now = LocalDateTime.now();
        if (u.getStatus() != null && !u.getStatus().isBlank()) {
            Status next = Status.valueOf(u.getStatus().trim().toUpperCase(Locale.ROOT));
            if (next != r.getStatus()) {
                r.setStatus(next);
                r.setStatusChangedAt(now);
                if (next == Status.AGREEMENT_SENT && r.getAgreementSentAt() == null)
                    r.setAgreementSentAt(now);
                if (next == Status.SIGNED && r.getSignedAt() == null) r.setSignedAt(now);
                if ((next == Status.SIGNED || next == Status.DEPOSIT_PAID)
                        && r.getPaymentDueAt() == null)
                    r.setPaymentDueAt(plusBusinessDays(now, paymentDueDays));
                if (next == Status.PAID) {
                    r.setPaidAt(now);
                    if (r.getAmountPaid() == null || r.getAmountPaid().signum() == 0)
                        r.setAmountPaid(r.getAmount());
                }
            }
        }
        if (u.getAmountPaid() != null) {
            if (u.getAmountPaid().signum() < 0)
                throw new BusinessException("Amount paid cannot be negative");
            r.setAmountPaid(u.getAmountPaid());
            if (r.getAmountPaid().compareTo(r.getAmount()) >= 0
                    && r.getAmount().signum() > 0
                    && r.getStatus().open()) {
                r.setStatus(Status.PAID);
                r.setStatusChangedAt(now);
                if (r.getPaidAt() == null) r.setPaidAt(now);
            } else if (r.getAmountPaid().signum() > 0
                    && (r.getStatus() == Status.REQUESTED
                            || r.getStatus() == Status.AGREEMENT_SENT
                            || r.getStatus() == Status.SIGNED)) {
                r.setStatus(Status.DEPOSIT_PAID);
                r.setStatusChangedAt(now);
                if (r.getPaymentDueAt() == null)
                    r.setPaymentDueAt(plusBusinessDays(now, paymentDueDays));
            }
        }
        if (u.getAmount() != null && u.getAmount().signum() >= 0) r.setAmount(u.getAmount());
        if (u.getPaymentDueAt() != null) {
            String v = u.getPaymentDueAt().trim();
            if (v.isEmpty()) r.setPaymentDueAt(null);
            else {
                try {
                    r.setPaymentDueAt(
                            v.length() <= 10
                                    ? java.time.LocalDate.parse(v).atTime(17, 0)
                                    : LocalDateTime.parse(v));
                } catch (java.time.format.DateTimeParseException e) {
                    throw new BusinessException("Payment due date must be a date like 2026-12-05");
                }
            }
        }
        if (u.getAdminNotes() != null) r.setAdminNotes(blankToNull(u.getAdminNotes()));
        if (u.getAssignedTo() != null) r.setAssignedTo(blankToNull(u.getAssignedTo()));
        if (u.getBoothPreference() != null)
            r.setBoothPreference(blankToNull(u.getBoothPreference()));
        SponsorshipReservation saved = repository.save(r);
        if (saved.getStatus() == Status.PAID) boothService.sell(saved.getId());
        if (saved.getStatus() == Status.CANCELLED) boothService.release(saved.getId());
        applications.sync(saved);
        if (saved.getStatus() != before) paid(saved);
        return row(saved);
    }

    /** Admin assigns (or replaces) the booths of a reservation. */
    @Transactional
    public AdminRow assignBooths(UUID id, List<String> codes) {
        SponsorshipReservation r = load(id);
        if (!r.getStatus().open()) throw new BusinessException("The reservation is cancelled");
        boothService.hold(r, codes == null ? List.of() : codes);
        return row(r);
    }

    /** Frees booth holds that ran out and notes it on the reservation. Returns how many. */
    @Transactional
    public int expireBoothHolds() {
        Set<UUID> affected = boothService.expireHolds();
        for (UUID id : affected) {
            repository
                    .findById(id)
                    .ifPresent(
                            r -> {
                                String note =
                                        "Booth hold expired on " + LocalDateTime.now().withNano(0);
                                r.setAdminNotes(
                                        r.getAdminNotes() == null
                                                ? note
                                                : r.getAdminNotes() + "\n" + note);
                                repository.save(r);
                            });
        }
        return affected.size();
    }

    public static LocalDateTime plusBusinessDays(LocalDateTime from, int days) {
        LocalDateTime t = from;
        int left = days;
        while (left > 0) {
            t = t.plusDays(1);
            java.time.DayOfWeek d = t.getDayOfWeek();
            if (d != java.time.DayOfWeek.SATURDAY && d != java.time.DayOfWeek.SUNDAY) left--;
        }
        return t;
    }

    /** Resend the confirmation with the agreement; moves REQUESTED to AGREEMENT_SENT. */
    @Transactional(readOnly = true)
    public void sendAgreement(UUID id) {
        mail.sendConfirmation(load(id), true);
    }

    @Transactional
    public AdminRow remind(UUID id) {
        SponsorshipReservation r = load(id);
        if (!r.getStatus().open() || r.getStatus() == Status.PAID) {
            throw new BusinessException("Nothing to remind: the reservation is " + r.getStatus());
        }
        r.setLastReminderAt(LocalDateTime.now());
        r.setReminderCount(r.getReminderCount() + 1);
        SponsorshipReservation saved = repository.save(r);
        afterCommit(() -> mail.sendReminder(saved));
        return row(saved);
    }

    /**
     * Reservations that have not moved for {@code afterBusinessDays} business days get one
     * reminder, at most {@code maxReminders} in total. Returns how many were sent.
     */
    @Transactional
    public int sendDueReminders(int afterBusinessDays, int maxReminders) {
        LocalDateTime cutoff = minusBusinessDays(LocalDateTime.now(), afterBusinessDays);
        int sent = 0;
        for (SponsorshipReservation r :
                repository.findByStatusInAndStatusChangedAtBefore(
                        List.of(Status.REQUESTED, Status.AGREEMENT_SENT), cutoff)) {
            if (r.getReminderCount() >= maxReminders) continue;
            if (r.getLastReminderAt() != null && r.getLastReminderAt().isAfter(cutoff)) continue;
            r.setLastReminderAt(LocalDateTime.now());
            r.setReminderCount(r.getReminderCount() + 1);
            SponsorshipReservation saved = repository.save(r);
            afterCommit(() -> mail.sendReminder(saved));
            sent++;
        }
        return sent;
    }

    /**
     * "Payment due" emails for signed or part-paid reservations past their due date: the first on
     * the day after it passes, then every few business days, at most a few times.
     */
    @Transactional
    public int sendPaymentDueReminders() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime cutoff = minusBusinessDays(now, paymentReminderEveryDays);
        int sent = 0;
        for (SponsorshipReservation r :
                repository.findByStatusInAndPaymentDueAtBefore(
                        List.of(Status.SIGNED, Status.DEPOSIT_PAID), now)) {
            if (!r.overdue(now)) continue;
            if (r.getPaymentReminderCount() >= paymentReminderMax) continue;
            if (r.getLastPaymentReminderAt() != null
                    && r.getLastPaymentReminderAt().isAfter(cutoff)) continue;
            r.setLastPaymentReminderAt(now);
            r.setPaymentReminderCount(r.getPaymentReminderCount() + 1);
            SponsorshipReservation saved = repository.save(r);
            afterCommit(() -> mail.sendPaymentDue(saved));
            sent++;
        }
        return sent;
    }

    // ---------------------------------------------------------------- helpers

    static LocalDateTime minusBusinessDays(LocalDateTime from, int days) {
        LocalDateTime t = from;
        int left = days;
        while (left > 0) {
            t = t.minusDays(1);
            java.time.DayOfWeek d = t.getDayOfWeek();
            if (d != java.time.DayOfWeek.SATURDAY && d != java.time.DayOfWeek.SUNDAY) left--;
        }
        return t;
    }

    @Transactional(readOnly = true)
    public SponsorshipReservation loadForAdmin(UUID id) {
        return load(id);
    }

    private SponsorshipReservation load(UUID id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation", id));
    }

    private String newReference() {
        for (int i = 0; i < 20; i++) {
            StringBuilder sb = new StringBuilder("RSV-");
            for (int k = 0; k < 6; k++)
                sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            if (!repository.existsByReferenceIgnoreCase(sb.toString())) return sb.toString();
        }
        throw new IllegalStateException("Could not allocate a reservation reference");
    }

    Confirmation toConfirmation(SponsorshipReservation r, List<String> boothCodes) {
        return Confirmation.builder()
                .reference(r.getReference())
                .packageName(r.getPackageName())
                .amount(r.getAmount())
                .currency(r.getCurrency())
                .status(r.getStatus().name())
                .email(r.getEmail())
                .bankAccounts(
                        SponsorshipPaymentDetails.ACCOUNTS.stream()
                                .map(a -> new BankAccount(a.bank(), a.number()))
                                .toList())
                .payee(SponsorshipPaymentDetails.PAYEE)
                .boothCodes(boothCodes)
                .boothsIncluded(BoothService.boothsForPackage(r.getPackageType()))
                .depositAmount(
                        paymentService.getIfAvailable() == null
                                ? null
                                : paymentService.getIfAvailable().depositFor(r))
                .checkoutAvailable(
                        paymentService.getIfAvailable() != null
                                && paymentService.getIfAvailable().checkoutAvailable())
                .build();
    }

    static AdminRow toRow(SponsorshipReservation r, List<String> boothCodes) {
        return AdminRow.builder()
                .id(r.getId())
                .reference(r.getReference())
                .complimentary(r.isComplimentary())
                .sponsorshipId(r.getSponsorship() != null ? r.getSponsorship().getId() : null)
                .packageName(r.getPackageName())
                .packageType(r.getPackageType())
                .amount(r.getAmount())
                .currency(r.getCurrency())
                .company(r.getCompany())
                .contactName(r.getContactName())
                .email(r.getEmail())
                .phone(r.getPhone())
                .tin(r.getTin())
                .boothPreference(r.getBoothPreference())
                .message(r.getMessage())
                .locale(r.getLocale())
                .status(r.getStatus().name())
                .amountPaid(r.getAmountPaid())
                .adminNotes(r.getAdminNotes())
                .assignedTo(r.getAssignedTo())
                .source(r.getSource())
                .agreementSentAt(r.getAgreementSentAt())
                .signedAt(r.getSignedAt())
                .paidAt(r.getPaidAt())
                .lastReminderAt(r.getLastReminderAt())
                .reminderCount(r.getReminderCount())
                .statusChangedAt(r.getStatusChangedAt())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .boothCodes(boothCodes)
                .boothsIncluded(BoothService.boothsForPackage(r.getPackageType()))
                .organizationId(r.getOrganization() != null ? r.getOrganization().getId() : null)
                .organizationName(
                        r.getOrganization() != null ? r.getOrganization().getName() : null)
                .interestId(r.getInterest() != null ? r.getInterest().getId() : null)
                .paymentDueAt(r.getPaymentDueAt())
                .paymentReminderCount(r.getPaymentReminderCount())
                .overdue(r.overdue(LocalDateTime.now()))
                .outstanding(r.outstanding())
                .exhibitorInvitedAt(r.getExhibitorInvitedAt())
                .build();
    }

    /** Admin: the organization's leads and reservations, newest first. */
    @Transactional(readOnly = true)
    public ReservationDtos.OrganizationExpo expoFor(UUID organizationId) {
        List<AdminRow> rows =
                repository.findByOrganizationIdOrderByCreatedAtDesc(organizationId).stream()
                        .map(this::row)
                        .toList();
        List<ReservationDtos.Lead> leads =
                interests.findByOrganizationIdOrderByCreatedAtDesc(organizationId).stream()
                        .map(
                                e ->
                                        ReservationDtos.Lead.builder()
                                                .id(e.getId())
                                                .createdAt(e.getCreatedAt())
                                                .email(e.getEmail())
                                                .phone(e.getPhoneNumber())
                                                .interestType(e.getInterestType())
                                                .sponsorshipId(
                                                        e.getSponsorship() != null
                                                                ? e.getSponsorship().getId()
                                                                : null)
                                                .packageName(
                                                        e.getSponsorship() != null
                                                                ? e.getSponsorship().getName()
                                                                : null)
                                                .reserveInvitedAt(e.getReserveInvitedAt())
                                                .build())
                        .toList();
        return ReservationDtos.OrganizationExpo.builder().reservations(rows).leads(leads).build();
    }

    /** Reservations linked to the signed-in user's organization, newest first. */
    @Transactional(readOnly = true)
    public List<ReservationDtos.ExhibitorRow> forOrganization(UUID organizationId) {
        return repository.findByOrganizationIdOrderByCreatedAtDesc(organizationId).stream()
                .map(
                        r ->
                                ReservationDtos.ExhibitorRow.builder()
                                        .reference(r.getReference())
                                        .packageName(r.getPackageName())
                                        .packageType(r.getPackageType())
                                        .amount(r.getAmount())
                                        .amountPaid(r.getAmountPaid())
                                        .currency(r.getCurrency())
                                        .status(r.getStatus().name())
                                        .boothCodes(boothService.codesFor(r.getId()))
                                        .boothsIncluded(
                                                BoothService.boothsForPackage(r.getPackageType()))
                                        .email(r.getEmail())
                                        .paidAt(r.getPaidAt())
                                        .complimentary(r.isComplimentary())
                                        .build())
                .toList();
    }

    /** Fires the exhibitor-provisioning listener once the surrounding transaction commits. */
    private void paid(SponsorshipReservation r) {
        if (r.getStatus() == Status.PAID || r.getStatus() == Status.DEPOSIT_PAID) {
            events.publishEvent(new ReservationPaidEvent(r.getId()));
        }
    }

    private static void afterCommit(Runnable run) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            run.run();
                        }
                    });
        } else {
            run.run();
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
