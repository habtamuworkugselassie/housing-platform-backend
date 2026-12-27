package com.housingplatform.reservation.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.dto.SponsoredOrganizationResponse;
import com.housingplatform.identity.service.SponsorshipService;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.dto.ReservationDtos.BoothExhibitor;
import com.housingplatform.reservation.dto.ReservationDtos.ExhibitorCard;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.ExhibitorDirectoryService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link ExhibitorDirectoryService}. */
@Service
@RequiredArgsConstructor
public class ExhibitorDirectoryServiceImpl implements ExhibitorDirectoryService {

    private final SponsorshipService sponsorships;
    private final SponsorshipReservationRepository reservations;
    private final BoothService boothService;

    @Override
    @Transactional(readOnly = true)
    public List<ExhibitorCard> list() {
        Map<UUID, List<String>> boothsByOrg = new HashMap<>();
        for (SponsorshipReservation r :
                reservations.findByStatusInOrderByCreatedAtDesc(
                        List.of(Status.DEPOSIT_PAID, Status.PAID))) {
            if (r.getOrganization() == null) continue;
            List<String> codes = boothService.codesFor(r.getId());
            if (!codes.isEmpty())
                boothsByOrg
                        .computeIfAbsent(r.getOrganization().getId(), k -> new ArrayList<>())
                        .addAll(codes);
        }
        List<ExhibitorCard> out = new ArrayList<>();
        for (SponsoredOrganizationResponse o : sponsorships.getActiveSponsoredOrganizations()) {
            out.add(
                    ExhibitorCard.builder()
                            .organizationId(o.getId())
                            .name(o.getName())
                            .sample(o.isSample())
                            .logoUrl(o.getLogoUrl())
                            .organizationType(o.getOrganizationType())
                            .city(o.getCity())
                            .packageType(o.getSponsorshipType())
                            .partnerRole(o.getPartnerRole())
                            .boothCodes(boothsByOrg.getOrDefault(o.getId(), List.of()))
                            .build());
        }
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, BoothExhibitor> boothOwners() {
        Map<UUID, String> logoByOrg = new HashMap<>();
        for (SponsoredOrganizationResponse o : sponsorships.getActiveSponsoredOrganizations()) {
            logoByOrg.put(o.getId(), o.getLogoUrl());
        }
        Map<String, BoothExhibitor> out = new HashMap<>();
        for (SponsorshipReservation r :
                reservations.findByStatusInOrderByCreatedAtDesc(
                        List.of(Status.DEPOSIT_PAID, Status.PAID))) {
            Organization org = r.getOrganization();
            if (org == null) continue;
            BoothExhibitor exhibitor =
                    BoothExhibitor.builder()
                            .id(org.getId())
                            .name(org.getName())
                            .slug(org.getSlug())
                            .logoUrl(logoByOrg.get(org.getId()))
                            .build();
            for (String code : boothService.codesFor(r.getId())) {
                out.putIfAbsent(code, exhibitor);
            }
        }
        return out;
    }
}
