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

        /**
         * The company's registration numbers, when it has given them. One that is missing is filled
         * with a marked placeholder, so a confirmed sponsor shows as fully verified.
         */
        private String businessRegistrationNumber;

        private String licenseNumber;
        private String vatNumber;
        private String tinNumber;

        private BigDecimal amountPaid;
        private List<String> booths = new ArrayList<>();
        private List<Project> projects = new ArrayList<>();
        private List<Offer> offers = new ArrayList<>();

        /** The company's own logo, bundled under {@code seed/media/<key>/}. */
        private Image logo;

        /** Photos of the company's projects, products or works, from its own pages. */
        private List<Image> media = new ArrayList<>();

        /** Unit types a real estate company sells; loaded as properties. */
        private List<Unit> properties = new ArrayList<>();
    }

    /** A picture bundled with the application under {@code seed/media/<company key>/}. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Image {
        private String file;
        private String caption;
        private String sourceUrl;
    }

    /**
     * A unit type a real estate company publishes (a two-bedroom apartment in a named project,
     * say); loaded as a property. Nothing is guessed: without a type and a construction status it
     * is not loaded, and a field the company does not publish stays empty.
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Unit {
        private String title;
        private String description;
        private com.housingplatform.property.domain.Property.PropertyType type;
        private com.housingplatform.property.domain.Property.PropertyCategory category;

        /** Name of the project (building) it belongs to, as written in {@code projects}. */
        private String project;

        private Integer bedrooms;
        private Integer bathrooms;
        private Double area;
        private BigDecimal priceEtb;
        private Integer floorNumber;
        private Integer totalFloors;
        private String address;
        private String city;
        private com.housingplatform.property.domain.Property.ConstructionStatus constructionStatus;
        private Integer constructionPercentage;
        private List<Image> images = new ArrayList<>();
        private String sourceUrl;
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

        /** Pictures of the building itself, bundled under {@code seed/media/<key>/}. */
        private List<Image> images = new ArrayList<>();
    }

    /** A product line or service the company offers; loaded as a marketplace listing. */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Offer {
        private String category;
        private String title;
        private String description;
        private String brand;
        private List<Image> images = new ArrayList<>();
    }

    // ---------------------------------------------------------------- report

    public record CompanyReport(
            String key,
            String name,
            String organization,
            int buildingsAdded,
            int listingsAdded,
            int propertiesAdded,
            int imagesAdded,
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
