package com.housingplatform.reservation.service;

import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.dto.ReservationDtos;
import com.housingplatform.reservation.dto.ReservationDtos.AdminCreate;
import com.housingplatform.reservation.dto.ReservationDtos.AdminRow;
import com.housingplatform.reservation.dto.ReservationDtos.AdminUpdate;
import com.housingplatform.reservation.dto.ReservationDtos.Confirmation;
import com.housingplatform.reservation.dto.ReservationDtos.Pipeline;
import com.housingplatform.reservation.dto.ReservationDtos.ReserveRequest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ReservationService {

    Confirmation reserve(ReserveRequest r);

    /**
     * The sponsor changes their own open reservation (package, booths, contact details) from the
     * form, instead of creating a second one. Allowed until the agreement is signed; the
     * confirmation and the re-filled agreement go out again.
     */
    Confirmation updateOwn(String reference, String email, ReserveRequest r);

    /** An admin enters a reservation taken by phone or in person. */
    AdminRow createManual(AdminCreate c, String by);

    Page<AdminRow> search(String q, Status status, Pageable pageable);

    Pipeline pipeline();

    AdminRow update(UUID id, AdminUpdate u);

    /** Admin assigns (or replaces) the booths of a reservation. */
    AdminRow assignBooths(UUID id, List<String> codes);

    /** Frees booth holds that ran out and notes it on the reservation. Returns how many. */
    int expireBoothHolds();

    /** Resend the confirmation with the agreement; moves REQUESTED to AGREEMENT_SENT. */
    void sendAgreement(UUID id);

    AdminRow remind(UUID id);

    /**
     * Reservations that have not moved for {@code afterBusinessDays} business days get one
     * reminder, at most {@code maxReminders} in total. Returns how many were sent.
     */
    int sendDueReminders(int afterBusinessDays, int maxReminders);

    /**
     * "Payment due" emails for signed or part-paid reservations past their due date: the first on
     * the day after it passes, then every few business days, at most a few times.
     */
    int sendPaymentDueReminders();

    SponsorshipReservation loadForAdmin(UUID id);

    Confirmation toConfirmation(SponsorshipReservation r, List<String> boothCodes);

    /** Admin: the organization's leads and reservations, newest first. */
    ReservationDtos.OrganizationExpo expoFor(UUID organizationId);

    /** Reservations linked to the signed-in user's organization, newest first. */
    List<ReservationDtos.ExhibitorRow> forOrganization(UUID organizationId);

    /** The open reservation behind a contact email, for the public form to load; empty if none. */
    java.util.Optional<ReservationDtos.OpenReservation> openFor(String email);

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

    static LocalDateTime plusBusinessDays(LocalDateTime from, int days) {
        LocalDateTime t = from;
        int left = days;
        while (left > 0) {
            t = t.plusDays(1);
            java.time.DayOfWeek d = t.getDayOfWeek();
            if (d != java.time.DayOfWeek.SATURDAY && d != java.time.DayOfWeek.SUNDAY) left--;
        }
        return t;
    }
}
