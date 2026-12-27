package com.housingplatform.reservation.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;
import lombok.Value;

public final class ReservationDtos {
    private ReservationDtos() {}

    @Data
    public static class ReserveRequest {
        /** Package id from /sponsorships/active. */
        private UUID sponsorshipId;

        /** An existing organization picked from the public lookup (pending ones allowed). */
        private UUID organizationId;

        @NotBlank(message = "Company is required")
        @Size(max = 200)
        private String company;

        @NotBlank(message = "Contact name is required")
        @Size(max = 200)
        private String contactName;

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 255)
        private String email;

        @Size(max = 50)
        private String phone;

        @Size(max = 40)
        private String tin;

        @Size(max = 200)
        private String boothPreference;

        @Size(max = 4000)
        private String message;

        @Size(max = 8)
        private String locale;

        @Size(max = 40)
        private String source;

        /** Booth codes the sponsor would like (optional, at most the package's booth count). */
        private List<String> boothCodes;

        /** Honeypot. */
        private String website;
    }

    @Value
    @Builder
    public static class BoothView {
        String code;
        String block;
        int col;
        int row;
        String boothType;
        int sizeSqm;
        BigDecimal priceEtb;
        String status;
        UUID reservationId;
        LocalDateTime holdExpiresAt;
        String notes;

        /**
         * The confirmed exhibitor holding this booth, so a visitor can find a company on the plan.
         * Public (null for an available booth, and for a tentative hold the directory does not show
         * yet); slug/logo are null for a contact-only reservation with no organization account.
         */
        UUID exhibitorId;

        String exhibitorName;
        String exhibitorSlug;
        String exhibitorLogoUrl;
    }

    /** Who holds a booth on the public plan: the same set the exhibitor directory shows. */
    @Value
    @Builder
    public static class BoothExhibitor {
        UUID id;
        String name;
        String slug;
        String logoUrl;
    }

    /** Public map payload: booths with their confirmed exhibitor, plus counts. */
    @Value
    @Builder
    public static class BoothMap {
        List<BoothView> booths;
        Map<String, Long> counts;
        int holdBusinessDays;
    }

    @Data
    public static class BoothUpdate {
        private String status;
        private String boothType;
        private BigDecimal priceEtb;
        private String notes;
    }

    /** One change for several booths. */
    @Data
    public static class BoothBulkUpdate {
        private List<String> codes;
        private String status;
        private String boothType;
        private BigDecimal priceEtb;
        private String notes;
    }

    @Data
    public static class BoothAssign {
        private List<String> codes;
    }

    /** A reservation entered by an admin (phone, meeting, email). */
    @Data
    public static class AdminCreate {
        private UUID sponsorshipId;

        /** An existing organization to attach; when null one is found by email or created. */
        private UUID organizationId;

        @NotBlank(message = "Company is required")
        @Size(max = 200)
        private String company;

        @NotBlank(message = "Contact name is required")
        @Size(max = 200)
        private String contactName;

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 255)
        private String email;

        @Size(max = 50)
        private String phone;

        @Size(max = 40)
        private String tin;

        @Size(max = 200)
        private String boothPreference;

        @Size(max = 4000)
        private String message;

        @Size(max = 8)
        private String locale;

        private List<String> boothCodes;

        /** Starting stage; default REQUESTED. */
        private String status;

        private BigDecimal amount;
        private BigDecimal amountPaid;
        private String adminNotes;
        private String assignedTo;

        /** Email the sponsor the agreement and bank details now. */
        private boolean sendEmail = true;
    }

    @Value
    @Builder
    public static class Confirmation {
        String reference;
        String packageName;
        BigDecimal amount;
        String currency;
        String status;
        String email;
        List<BankAccount> bankAccounts;
        String payee;
        List<String> boothCodes;
        int boothsIncluded;
        BigDecimal depositAmount;
        boolean checkoutAvailable;
    }

    public record BankAccount(String bank, String number) {}

    /** The open reservation a contact already has, loaded into the public form to update. */
    @Value
    @Builder
    public static class OpenReservation {
        String reference;
        String email;
        UUID sponsorshipId;
        String packageName;
        String status;

        /** Still changeable by the sponsor (before the agreement is signed). */
        boolean editable;

        List<String> boothCodes;
        UUID organizationId;
        String organizationName;
        String company;
        String contactName;
        String phone;
        String tin;
        String boothPreference;
        String message;
    }

    @Data
    public static class CheckoutRequest {
        @NotBlank private String email;

        /** DEPOSIT or BALANCE; default DEPOSIT. */
        private String purpose;

        /** TELEBIRR, CBE_BIRR, MPESA, AWASH_BIRR or CARD. */
        private String method;
    }

    @Value
    @Builder
    public static class CheckoutResponse {
        String txRef;
        String checkoutUrl;
        BigDecimal amount;
        String currency;
        String purpose;
    }

    @Value
    @Builder
    public static class PaymentView {
        String txRef;
        String purpose;
        BigDecimal amount;
        String currency;
        String status;
        String checkoutUrl;
        String method;
        LocalDateTime paidAt;
        LocalDateTime createdAt;
    }

    /** What a sponsor sees on the reservation page (reference + email). */
    @Value
    @Builder
    public static class StatusView {
        String reference;
        String packageName;
        String company;
        String contactName;
        BigDecimal amount;
        BigDecimal amountPaid;
        BigDecimal outstanding;
        BigDecimal depositAmount;
        int depositPercent;

        /** Chapa's per-transaction ceiling; the next online payment is capped at it. */
        BigDecimal onlineMax;

        BigDecimal nextOnlineAmount;
        boolean depositPaid;
        String currency;
        String status;
        String locale;
        List<String> boothCodes;
        LocalDateTime paymentDueAt;
        boolean overdue;
        boolean checkoutAvailable;
        List<PaymentView> payments;
        List<BankAccount> bankAccounts;
        String payee;
    }

    @Value
    @Builder
    public static class AdminRow {
        UUID id;
        String reference;

        /** Granted by an admin without payment; the amount is zero by design. */
        boolean complimentary;

        UUID sponsorshipId;
        String packageName;
        String packageType;
        BigDecimal amount;
        String currency;
        String company;
        String contactName;
        String email;
        String phone;
        String tin;
        String boothPreference;
        String message;
        String locale;
        String status;
        BigDecimal amountPaid;
        String adminNotes;
        String assignedTo;
        String source;
        LocalDateTime agreementSentAt;
        LocalDateTime signedAt;
        LocalDateTime paidAt;
        LocalDateTime lastReminderAt;
        int reminderCount;
        LocalDateTime statusChangedAt;
        LocalDateTime createdAt;
        LocalDateTime updatedAt;
        List<String> boothCodes;
        int boothsIncluded;
        UUID organizationId;
        String organizationName;
        UUID interestId;
        LocalDateTime exhibitorInvitedAt;
        LocalDateTime paymentDueAt;
        int paymentReminderCount;
        boolean overdue;
        BigDecimal outstanding;
    }

    /** Everything expo-related about one organization, for the admin organization pane. */
    @Data
    @Builder
    public static class OrganizationExpo {
        List<AdminRow> reservations;
        List<Lead> leads;
    }

    @Data
    @Builder
    public static class Lead {
        UUID id;
        LocalDateTime createdAt;
        String email;
        String phone;
        String interestType;
        UUID sponsorshipId;
        String packageName;
        LocalDateTime reserveInvitedAt;
    }

    /** One card on the public exhibitor directory. */
    @Data
    @Builder
    public static class ExhibitorCard {
        UUID organizationId;
        String name;
        boolean sample;
        String logoUrl;
        String organizationType;
        String city;
        String packageType;
        String partnerRole;
        List<String> boothCodes;
    }

    /** What a signed-in exhibitor sees of its own reservations. */
    @Data
    @Builder
    public static class ExhibitorRow {
        String reference;
        String packageName;
        String packageType;
        BigDecimal amount;
        BigDecimal amountPaid;
        String currency;
        String status;
        List<String> boothCodes;
        int boothsIncluded;
        String email;
        LocalDateTime paidAt;

        /** Granted by an admin: nothing is owed and nothing was paid. */
        boolean complimentary;
    }

    @Data
    public static class AdminUpdate {
        private String status;
        private BigDecimal amountPaid;
        private String adminNotes;
        private String assignedTo;
        private String boothPreference;
        private BigDecimal amount;

        /** ISO date-time; an empty string clears the due date. */
        private String paymentDueAt;
    }

    @Value
    @Builder
    public static class Pipeline {
        long openCount;
        BigDecimal openValue;
        BigDecimal paidValue;
        long overdueCount;
        BigDecimal overdueValue;
        Map<String, StatusTotal> byStatus;
        Map<String, Long> booths;
    }

    public record StatusTotal(long count, BigDecimal value, BigDecimal paid) {}
}
