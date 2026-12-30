package com.housingplatform.reservation.service.impl;

import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate;
import com.housingplatform.reservation.dto.ReservationDtos.BoothView;
import com.housingplatform.reservation.repository.BoothRepository;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.BoothService;
import com.housingplatform.reservation.service.ReservationMailService;
import com.housingplatform.reservation.service.ReservationService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link BoothService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class BoothServiceImpl implements BoothService {

    private final BoothRepository booths;
    private final SponsorshipReservationRepository reservations;

    @Override
    @Transactional(readOnly = true)
    public List<BoothView> list() {
        return booths.findAllByOrderByBlockAscMapRowAscMapColAsc().stream()
                .map(BoothServiceImpl::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> counts() {
        Map<String, Long> m = new LinkedHashMap<>();
        for (Booth.Status s : Booth.Status.values()) m.put(s.name(), 0L);
        for (Object[] row : booths.countsByStatus())
            m.put(((Booth.Status) row[0]).name(), ((Number) row[1]).longValue());
        m.put("TOTAL", booths.count());
        return m;
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> codesFor(UUID reservationId) {
        return booths.findByReservationId(reservationId).stream()
                .map(Booth::getCode)
                .sorted()
                .toList();
    }

    /**
     * Holds the given booths for a reservation, replacing any it already held. Refuses booths that
     * are not available and more booths than the package carries.
     */
    @Override
    @Transactional
    public List<String> hold(SponsorshipReservation r, Collection<String> rawCodes) {
        Set<String> codes = normalise(rawCodes);
        int max = BoothService.boothsForPackage(r.getPackageType());
        if (codes.size() > max) {
            throw new BusinessException(
                    max == 0
                            ? "This package has no booth (digital participation)"
                            : "This package carries "
                                    + max
                                    + " booth(s); "
                                    + codes.size()
                                    + " were chosen");
        }
        List<Booth> current = booths.findByReservationId(r.getId());
        for (Booth b : current) {
            if (!codes.contains(b.getCode()) && b.getStatus() == Booth.Status.HELD) free(b);
        }
        if (codes.isEmpty()) {
            booths.saveAll(current);
            return List.of();
        }
        List<Booth> wanted = booths.findByCodeInIgnoreCase(codes);
        if (wanted.size() != codes.size()) throw new BusinessException("Unknown booth code");
        java.util.Set<Booth.Type> allowed = BoothService.allowedTypesFor(r.getPackageType());
        // The booths may not be worth more than the package: a 250,000 package cannot carry a
        // 450,000 front-row booth, nor two booths that together pass the package price.
        java.math.BigDecimal worth =
                wanted.stream()
                        .map(
                                b ->
                                        b.getPriceEtb() == null
                                                ? java.math.BigDecimal.ZERO
                                                : b.getPriceEtb())
                        .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        if (r.getAmount() != null && worth.compareTo(r.getAmount()) > 0) {
            throw new BusinessException(
                    "The booths chosen are worth "
                            + ReservationMailService.money(worth)
                            + " ETB, more than the "
                            + r.getPackageName()
                            + " package ("
                            + ReservationMailService.money(r.getAmount())
                            + " ETB). Pick booths within the package or choose a bigger package.");
        }
        for (Booth b : wanted) {
            boolean mine =
                    b.getReservation() != null && b.getReservation().getId().equals(r.getId());
            if (!mine && b.getStatus() != Booth.Status.AVAILABLE) {
                throw new BusinessException("Booth " + b.getCode() + " is no longer available");
            }
            if (!allowed.contains(b.getBoothType())) {
                throw new BusinessException(
                        "Booth "
                                + b.getCode()
                                + " is a "
                                + b.getBoothType().name().toLowerCase(Locale.ROOT)
                                + " booth, not included in the "
                                + r.getPackageName()
                                + " package");
            }
            b.setReservation(r);
            b.setStatus(
                    r.getStatus() == SponsorshipReservation.Status.PAID
                            ? Booth.Status.SOLD
                            : Booth.Status.HELD);
            b.setHoldExpiresAt(
                    ReservationService.plusBusinessDays(LocalDateTime.now(), HOLD_BUSINESS_DAYS));
        }
        booths.saveAll(current);
        booths.saveAll(wanted);
        return wanted.stream().map(Booth::getCode).sorted().toList();
    }

    @Override
    @Transactional
    public void release(UUID reservationId) {
        List<Booth> held = booths.findByReservationId(reservationId);
        held.forEach(this::free);
        booths.saveAll(held);
    }

    /** A deposit was paid: the hold no longer expires. */
    @Override
    @Transactional
    public void firmUp(UUID reservationId) {
        List<Booth> held = booths.findByReservationId(reservationId);
        for (Booth b : held) b.setHoldExpiresAt(null);
        booths.saveAll(held);
    }

    @Override
    @Transactional
    public void sell(UUID reservationId) {
        List<Booth> held = booths.findByReservationId(reservationId);
        for (Booth b : held) {
            b.setStatus(Booth.Status.SOLD);
            b.setHoldExpiresAt(null);
        }
        booths.saveAll(held);
    }

    /** Frees holds whose time ran out. Returns the reservation ids that lost booths. */
    @Override
    @Transactional
    public Set<UUID> expireHolds() {
        Set<UUID> affected = new LinkedHashSet<>();
        List<Booth> expired =
                booths.findByStatusAndHoldExpiresAtBefore(Booth.Status.HELD, LocalDateTime.now());
        for (Booth b : expired) {
            if (b.getReservation() != null) affected.add(b.getReservation().getId());
            free(b);
        }
        booths.saveAll(expired);
        if (!expired.isEmpty()) log.info("Released {} expired booth hold(s)", expired.size());
        return affected;
    }

    @Override
    @Transactional
    public BoothView update(String code, BoothUpdate u) {
        Booth b =
                booths.findByCodeInIgnoreCase(List.of(code)).stream()
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Booth", code));
        apply(b, u);
        return toView(booths.save(b));
    }

    /** The same change applied to several booths at once (status, type, price, notes). */
    @Override
    @Transactional
    public List<BoothView> updateMany(Collection<String> rawCodes, BoothUpdate u) {
        Set<String> codes = normalise(rawCodes);
        if (codes.isEmpty()) return List.of();
        List<Booth> found = booths.findByCodeInIgnoreCase(codes);
        if (found.size() != codes.size()) throw new BusinessException("Unknown booth code");
        for (Booth b : found) apply(b, u);
        return booths.saveAll(found).stream().map(BoothServiceImpl::toView).toList();
    }

    @Override
    @Transactional
    public List<BoothView> releaseByCodes(Collection<String> rawCodes) {
        Set<String> codes = normalise(rawCodes);
        if (codes.isEmpty()) return List.of();
        List<Booth> found = booths.findByCodeInIgnoreCase(codes);
        if (found.size() != codes.size()) throw new BusinessException("Unknown booth code");
        // Group the released codes by the reservation they belonged to, so each affected
        // reservation gets one note; a booth with no reservation behind it is just freed.
        Map<SponsorshipReservation, List<String>> byReservation = new LinkedHashMap<>();
        for (Booth b : found) {
            SponsorshipReservation r = b.getReservation();
            if (r != null)
                byReservation.computeIfAbsent(r, k -> new java.util.ArrayList<>()).add(b.getCode());
            free(b);
        }
        if (!byReservation.isEmpty()) {
            String when =
                    PlatformTime.inAddis(LocalDateTime.now())
                            .format(
                                    java.time.format.DateTimeFormatter.ofPattern(
                                            "d MMM yyyy, HH:mm"));
            List<SponsorshipReservation> touched = new java.util.ArrayList<>();
            for (var e : byReservation.entrySet()) {
                SponsorshipReservation r = e.getKey();
                String note =
                        "Booth(s) "
                                + String.join(", ", e.getValue())
                                + " released by an admin on "
                                + when
                                + " (Addis Ababa).";
                r.setAdminNotes(appendNote(r.getAdminNotes(), note));
                touched.add(r);
            }
            reservations.saveAll(touched);
        }
        return booths.saveAll(found).stream().map(BoothServiceImpl::toView).toList();
    }

    /** Adds a line to a reservation's admin notes, keeping what was there. */
    private static String appendNote(String existing, String line) {
        if (existing == null || existing.isBlank()) return line;
        return existing.stripTrailing() + "\n" + line;
    }

    private static void apply(Booth b, BoothUpdate u) {
        if (u.getStatus() != null && !u.getStatus().isBlank()) {
            Booth.Status s = Booth.Status.valueOf(u.getStatus().trim().toUpperCase(Locale.ROOT));
            if (s == Booth.Status.AVAILABLE || s == Booth.Status.BLOCKED) {
                b.setReservation(null);
                b.setHoldExpiresAt(null);
            }
            b.setStatus(s);
        }
        if (u.getBoothType() != null && !u.getBoothType().isBlank()) {
            b.setBoothType(Booth.Type.valueOf(u.getBoothType().trim().toUpperCase(Locale.ROOT)));
        }
        if (u.getPriceEtb() != null) {
            if (u.getPriceEtb().signum() < 0)
                throw new BusinessException("Price cannot be negative");
            b.setPriceEtb(u.getPriceEtb());
        }
        if (u.getNotes() != null) b.setNotes(u.getNotes().isBlank() ? null : u.getNotes().trim());
    }

    /**
     * Sets the price of every booth of a type in one go (standard, corner, premium); types left out
     * of the map keep their prices. Returns how many booths each type now has at the new price.
     */
    @Override
    @Transactional
    public Map<String, Integer> setPricesByType(Map<Booth.Type, java.math.BigDecimal> prices) {
        Map<String, Integer> changed = new LinkedHashMap<>();
        if (prices == null || prices.isEmpty()) return changed;
        for (var e : prices.entrySet()) {
            if (e.getValue() == null || e.getValue().signum() < 0)
                throw new BusinessException("Price for " + e.getKey() + " must be zero or more");
        }
        List<Booth> all = booths.findAllByOrderByBlockAscMapRowAscMapColAsc();
        List<Booth> touched = new java.util.ArrayList<>();
        for (Booth b : all) {
            java.math.BigDecimal p = prices.get(b.getBoothType());
            if (p == null) continue;
            b.setPriceEtb(p);
            touched.add(b);
            changed.merge(b.getBoothType().name(), 1, Integer::sum);
        }
        booths.saveAll(touched);
        return changed;
    }

    private void free(Booth b) {
        b.setStatus(Booth.Status.AVAILABLE);
        b.setReservation(null);
        b.setHoldExpiresAt(null);
    }

    private static Set<String> normalise(Collection<String> raw) {
        Set<String> out = new LinkedHashSet<>();
        if (raw == null) return out;
        for (String c : raw) {
            if (c == null || c.isBlank()) continue;
            out.add(c.trim().toUpperCase(Locale.ROOT));
        }
        return out;
    }

    public static BoothView toView(Booth b) {
        return BoothView.builder()
                .code(b.getCode())
                .block(b.getBlock())
                .col(b.getMapCol())
                .row(b.getMapRow())
                .boothType(b.getBoothType().name())
                .sizeSqm(b.getSizeSqm())
                .priceEtb(b.getPriceEtb())
                .status(b.getStatus().name())
                .reservationId(b.getReservation() != null ? b.getReservation().getId() : null)
                .holdExpiresAt(b.getHoldExpiresAt())
                .notes(b.getNotes())
                .build();
    }
}
