package com.housingplatform.admin.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.property.domain.Building;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** The shape of {@code seed/confirmed-sponsors.json} and the report of loading it. */
public final class ConfirmedSponsorSeedDtos {

    private ConfirmedSponsorSeedDtos() {}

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

        /**
         * What the company agreed to pay. When absent the price of the tier's package is used; when
         * given, it is used for the reservation and its application as it is.
         */
        private BigDecimal amount;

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
            List<String> notes,
            /** What the reservation is for, taken from the package of the company's tier. */
            BigDecimal amount,
            /** Status of the sponsorship application that follows the reservation, if any. */
            String application,
            /** Booths on the list that someone else holds: release them and load again. */
            List<BlockedBooth> blockedBooths) {}

    /** A booth the company should get but another reservation (or a block) occupies. */
    public record BlockedBooth(String code, String status, String heldBy, String heldByCompany) {}

    public record Report(int companies, int organizationsCreated, List<CompanyReport> details) {}

    /** One company of the file and whether it is already on the platform. */
    public record CompanyStatus(
            String key,
            String name,
            boolean seed,
            boolean loaded,
            String organizationStatus,
            String tier,
            String reservation,
            String reservationStatus,
            List<String> booths,
            BigDecimal amount,
            BigDecimal amountPaid,
            String application) {}

    public record SeedStatus(int companies, int loaded, List<CompanyStatus> details) {}
}
