package com.housingplatform.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.housingplatform.identity.domain.OrganizationTinChange;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;

/** A TIN change request as the company and the admins read it. */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TinChangeResponse(
        UUID id,
        UUID organizationId,
        String organizationName,
        String currentTin,
        String requestedTin,
        String reason,
        OrganizationTinChange.Status status,
        OrganizationTinChange.EtradeOutcome etradeOutcome,
        String etradeBusinessName,
        Boolean etradeNameMatches,
        Boolean etradeLicenseActive,
        LocalDateTime etradeCheckedAt,
        /** The record eTrade returned when it was asked; the same shape as a lookup. */
        JsonNode etradeSnapshot,
        boolean tinUsedByOther,
        String requestedByName,
        String reviewedByName,
        LocalDateTime reviewedAt,
        String reviewNote,
        LocalDateTime createdAt) {}
