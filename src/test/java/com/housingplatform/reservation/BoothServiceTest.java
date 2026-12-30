package com.housingplatform.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.impl.BoothServiceImpl;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BoothServiceTest {

    private final BoothRepository repo = mock(BoothRepository.class);
    private final SponsorshipReservationRepository reservations =
            mock(SponsorshipReservationRepository.class);
    private final BoothService service = new BoothServiceImpl(repo, reservations);

    private static Booth booth(String code, Booth.Status status) {
        Booth b =
                Booth.builder()
                        .code(code)
                        .block("B")
                        .mapCol(3)
                        .mapRow(1)
                        .boothType(Booth.Type.CORNER)
                        .sizeSqm(9)
                        .priceEtb(new BigDecimal("300000"))
                        .status(status)
                        .build();
        b.setId(UUID.randomUUID());
        return b;
    }

    @Test
    void appliesOneChangeToSeveralBooths() {
        Booth a = booth("B101", Booth.Status.AVAILABLE);
        Booth b = booth("B102", Booth.Status.HELD);
        b.setReservation(reservation("GOLD"));
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(a, b));
        when(repo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        var u = new ReservationDtos.BoothUpdate();
        u.setBoothType("premium");
        u.setStatus("blocked");
        u.setPriceEtb(new BigDecimal("450000"));
        var out = service.updateMany(List.of("b101", "B102"), u);
        assertThat(out).hasSize(2);
        assertThat(a.getBoothType()).isEqualTo(Booth.Type.PREMIUM);
        assertThat(b.getStatus()).isEqualTo(Booth.Status.BLOCKED);
        assertThat(b.getReservation()).isNull(); // blocking frees the hold
        assertThat(b.getPriceEtb()).isEqualByComparingTo("450000");
    }

    @Test
    void releasesAnOrphanHeldBoothWithNoReservationBehindIt() {
        Booth stuck = booth("A101", Booth.Status.HELD); // labelled held, no reservation
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(stuck));
        when(repo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        var out = service.releaseByCodes(List.of(" a101 "));

        assertThat(out).hasSize(1);
        assertThat(stuck.getStatus()).isEqualTo(Booth.Status.AVAILABLE);
        assertThat(stuck.getReservation()).isNull();
        assertThat(stuck.getHoldExpiresAt()).isNull();
        // No reservation to touch.
        org.mockito.Mockito.verifyNoInteractions(reservations);
    }

    @Test
    void releasingAReservationBackedBoothDetachesItAndNotesTheReservation() {
        SponsorshipReservation gold = reservation("GOLD");
        Booth held = booth("A102", Booth.Status.HELD);
        held.setReservation(gold);
        held.setHoldExpiresAt(LocalDateTime.now().plusDays(5));
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(held));
        when(repo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        when(reservations.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        service.releaseByCodes(List.of("A102"));

        assertThat(held.getStatus()).isEqualTo(Booth.Status.AVAILABLE);
        assertThat(held.getReservation()).isNull(); // no longer tied to the reservation
        assertThat(held.getHoldExpiresAt()).isNull();
        // The reservation is updated: a note records the release.
        assertThat(gold.getAdminNotes()).contains("A102").contains("released by an admin");
        org.mockito.Mockito.verify(reservations).saveAll(any());
    }

    @Test
    void releaseRefusesAnUnknownBoothCode() {
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of());
        assertThatThrownBy(() -> service.releaseByCodes(List.of("Z999")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Unknown booth code");
    }

    @Test
    void setsPricesForAWholeBoothType() {
        Booth corner = booth("B101", Booth.Status.AVAILABLE);
        Booth standard = booth("01", Booth.Status.AVAILABLE);
        standard.setBoothType(Booth.Type.STANDARD);
        when(repo.findAllByOrderByBlockAscMapRowAscMapColAsc())
                .thenReturn(List.of(corner, standard));
        when(repo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        var changed =
                service.setPricesByType(
                        java.util.Map.of(Booth.Type.CORNER, new BigDecimal("320000")));
        assertThat(changed).containsEntry("CORNER", 1).doesNotContainKey("STANDARD");
        assertThat(corner.getPriceEtb()).isEqualByComparingTo("320000");
        assertThat(standard.getPriceEtb()).isEqualByComparingTo("300000"); // untouched
        assertThatThrownBy(
                        () ->
                                service.setPricesByType(
                                        java.util.Map.of(Booth.Type.PREMIUM, new BigDecimal("-1"))))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void refusesBoothsWorthMoreThanThePackage() {
        SponsorshipReservation silver = reservation("SILVER");
        silver.setAmount(new BigDecimal("250000"));
        Booth corner = booth("B101", Booth.Status.AVAILABLE); // 300,000
        when(repo.findByReservationId(silver.getId())).thenReturn(List.of());
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(corner));
        assertThatThrownBy(() -> service.hold(silver, List.of("B101")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("worth 300,000 ETB")
                .hasMessageContaining("250,000");

        // Two booths that together pass a Gold package are refused as well.
        SponsorshipReservation gold = reservation("GOLD");
        gold.setAmount(new BigDecimal("500000"));
        Booth b1 = booth("B101", Booth.Status.AVAILABLE);
        Booth b2 = booth("B102", Booth.Status.AVAILABLE);
        when(repo.findByReservationId(gold.getId())).thenReturn(List.of());
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(b1, b2));
        assertThatThrownBy(() -> service.hold(gold, List.of("B101", "B102")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("worth 600,000 ETB");
    }

    private static SponsorshipReservation reservation(String type) {
        SponsorshipReservation r =
                SponsorshipReservation.builder()
                        .reference("RSV-A")
                        .packageName("x")
                        .packageType(type)
                        .amount(new BigDecimal("5000000"))
                        .currency("ETB")
                        .company("c")
                        .contactName("n")
                        .email("e@x")
                        .locale("en")
                        .status(SponsorshipReservation.Status.REQUESTED)
                        .amountPaid(BigDecimal.ZERO)
                        .statusChangedAt(LocalDateTime.now())
                        .build();
        r.setId(UUID.randomUUID());
        return r;
    }

    @Test
    void packageBoothCountsFollowTheBoothSizes() {
        assertThat(BoothService.boothsForPackage("EXCLUSIVE")).isEqualTo(6);
        assertThat(BoothService.boothsForPackage("PLATINUM")).isEqualTo(3);
        assertThat(BoothService.boothsForPackage("GOLD")).isEqualTo(2);
        assertThat(BoothService.boothsForPackage("SILVER")).isEqualTo(1);
        assertThat(BoothService.boothsForPackage("SPECIAL")).isZero();
    }

    @Test
    void holdsAvailableBoothsForTenBusinessDaysAndRefusesTooMany() {
        SponsorshipReservation gold = reservation("GOLD");
        Booth b101 = booth("B101", Booth.Status.AVAILABLE);
        Booth b102 = booth("B102", Booth.Status.AVAILABLE);
        when(repo.findByReservationId(gold.getId())).thenReturn(List.of());
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(b101, b102));
        when(repo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

        List<String> held = service.hold(gold, List.of(" b101", "B102 "));
        assertThat(held).containsExactly("B101", "B102");
        assertThat(b101.getStatus()).isEqualTo(Booth.Status.HELD);
        assertThat(b101.getReservation()).isSameAs(gold);
        assertThat(b101.getHoldExpiresAt()).isAfter(LocalDateTime.now().plusDays(11));

        assertThatThrownBy(() -> service.hold(gold, List.of("B101", "B102", "B103")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("2 booth");
    }

    @Test
    void refusesABoothSomeoneElseHolds() {
        SponsorshipReservation r = reservation("SILVER");
        Booth taken = booth("C101", Booth.Status.HELD);
        taken.setReservation(reservation("GOLD"));
        when(repo.findByReservationId(r.getId())).thenReturn(List.of());
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(taken));
        assertThatThrownBy(() -> service.hold(r, List.of("C101")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("no longer available");
    }

    @Test
    void expiredHoldsAreFreedAndReportTheirReservations() {
        SponsorshipReservation r = reservation("GOLD");
        Booth old = booth("A101", Booth.Status.HELD);
        old.setReservation(r);
        old.setHoldExpiresAt(LocalDateTime.now().minusDays(1));
        when(repo.findByStatusAndHoldExpiresAtBefore(any(), any())).thenReturn(List.of(old));
        when(repo.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(service.expireHolds()).containsExactly(r.getId());
        assertThat(old.getStatus()).isEqualTo(Booth.Status.AVAILABLE);
        assertThat(old.getReservation()).isNull();
    }

    @Test
    void premiumBoothsAreForTheTopTiersOnly() {
        assertThat(BoothService.allowedTypesFor("GOLD"))
                .containsExactlyInAnyOrder(Booth.Type.CORNER, Booth.Type.STANDARD);
        assertThat(BoothService.allowedTypesFor("SILVER"))
                .containsExactlyInAnyOrder(Booth.Type.CORNER, Booth.Type.STANDARD);
        assertThat(BoothService.allowedTypesFor("SPECIAL")).doesNotContain(Booth.Type.PREMIUM);
        assertThat(BoothService.allowedTypesFor("PLATINUM")).hasSize(3);

        SponsorshipReservation gold = reservation("GOLD");
        Booth premium = booth("B101", Booth.Status.AVAILABLE);
        premium.setBoothType(Booth.Type.PREMIUM);
        when(repo.findByReservationId(gold.getId())).thenReturn(List.of());
        when(repo.findByCodeInIgnoreCase(anyCollection())).thenReturn(List.of(premium));
        assertThatThrownBy(() -> service.hold(gold, List.of("B101")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("premium booth");
        assertThat(premium.getStatus()).isEqualTo(Booth.Status.AVAILABLE);
    }
}
