package com.housingplatform.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.dto.SponsoredOrganizationResponse;
import com.housingplatform.identity.service.SponsorshipService;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.domain.SponsorshipReservation.Status;
import com.housingplatform.reservation.dto.ReservationDtos.BoothExhibitor;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.impl.ExhibitorDirectoryServiceImpl;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExhibitorDirectoryServiceTest {

    private final SponsorshipService sponsorships = mock(SponsorshipService.class);
    private final SponsorshipReservationRepository reservations =
            mock(SponsorshipReservationRepository.class);
    private final BoothService booths = mock(BoothService.class);
    private final ExhibitorDirectoryServiceImpl service =
            new ExhibitorDirectoryServiceImpl(sponsorships, reservations, booths);

    private static Organization org(UUID id, String name, String slug) {
        Organization o = new Organization();
        o.setId(id);
        o.setName(name);
        o.setSlug(slug);
        return o;
    }

    private static SponsorshipReservation reservation(UUID id, Organization org) {
        SponsorshipReservation r = new SponsorshipReservation();
        r.setId(id);
        r.setStatus(Status.PAID);
        r.setOrganization(org);
        return r;
    }

    @Test
    void boothOwnersNamesEachBoothOfAConfirmedExhibitorWithItsPageAndLogo() {
        UUID orgId = UUID.randomUUID();
        UUID resId = UUID.randomUUID();
        when(sponsorships.getActiveSponsoredOrganizations())
                .thenReturn(
                        List.of(
                                SponsoredOrganizationResponse.builder()
                                        .id(orgId)
                                        .name("Dream Team Trading PLC")
                                        .logoUrl("/api/v1/uploads/organizations/x/logo.png")
                                        .build()));
        when(reservations.findByStatusInOrderByCreatedAtDesc(any()))
                .thenReturn(
                        List.of(
                                reservation(
                                        resId,
                                        org(orgId, "Dream Team Trading PLC", "dream-team"))));
        when(booths.codesFor(resId)).thenReturn(List.of("B101", "B102"));

        Map<String, BoothExhibitor> owners = service.boothOwners();

        assertThat(owners).containsKeys("B101", "B102");
        BoothExhibitor e = owners.get("B101");
        assertThat(e.getId()).isEqualTo(orgId);
        assertThat(e.getName()).isEqualTo("Dream Team Trading PLC");
        assertThat(e.getSlug()).isEqualTo("dream-team");
        assertThat(e.getLogoUrl()).isEqualTo("/api/v1/uploads/organizations/x/logo.png");
    }

    @Test
    void boothOwnersSkipsAContactOnlyReservationWithNoOrganization() {
        when(sponsorships.getActiveSponsoredOrganizations()).thenReturn(List.of());
        when(reservations.findByStatusInOrderByCreatedAtDesc(any()))
                .thenReturn(List.of(reservation(UUID.randomUUID(), null)));

        assertThat(service.boothOwners()).isEmpty();
    }
}
