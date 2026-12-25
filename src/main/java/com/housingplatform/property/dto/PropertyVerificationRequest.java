package com.housingplatform.property.dto;

import jakarta.validation.constraints.Size;

/** What the seller states about the parcel and its owner. Nothing is required until it is sent. */
public record PropertyVerificationRequest(
        @Size(max = 120) String subCity,
        @Size(max = 60) String woreda,
        @Size(max = 60) String houseNumber,
        @Size(max = 120) String parcelUpic,
        @Size(max = 60) String unitNumber,
        @Size(max = 120) String titleDeedRef,
        @Size(max = 255) String ownerName,
        @Size(max = 40) String ownerFaydaNumber,
        Boolean listedByRepresentative) {}
