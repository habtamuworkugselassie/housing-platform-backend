package com.housingplatform.reservation.service;

import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.dto.ReservationDtos.BoothUpdate;
import com.housingplatform.reservation.dto.ReservationDtos.BoothView;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Booth inventory: who holds what, for how long, and what is left. */
public interface BoothService {

    /** A hold lasts as long as the agreement gives to pay in full. */
    int HOLD_BUSINESS_DAYS = 10;

    List<BoothView> list();

    Map<String, Long> counts();

    List<String> codesFor(UUID reservationId);

    /**
     * Holds the given booths for a reservation, replacing any it already held. Refuses booths that
     * are not available and more booths than the package carries.
     */
    List<String> hold(SponsorshipReservation r, Collection<String> rawCodes);

    void release(UUID reservationId);

    /** A deposit was paid: the hold no longer expires. */
    void firmUp(UUID reservationId);

    void sell(UUID reservationId);

    /** Frees holds whose time ran out. Returns the reservation ids that lost booths. */
    Set<UUID> expireHolds();

    BoothView update(String code, BoothUpdate u);

    /** The same change applied to several booths at once (status, type, price, notes). */
    List<BoothView> updateMany(Collection<String> rawCodes, BoothUpdate u);

    /**
     * Frees the given booths: each becomes AVAILABLE with no hold. A booth still tied to a
     * reservation is detached from it (so the reservation no longer shows it) and that reservation
     * is noted and saved; a booth labelled HELD with no reservation behind it is simply freed.
     */
    List<BoothView> releaseByCodes(Collection<String> rawCodes);

    /**
     * Sets the price of every booth of a type in one go (standard, corner, premium); types left out
     * of the map keep their prices. Returns how many booths each type now has at the new price.
     */
    Map<String, Integer> setPricesByType(Map<Booth.Type, java.math.BigDecimal> prices);

    /** How many 3×3 m booths a package carries (54, 27, 18, 9 m²; digital-only none). */
    static int boothsForPackage(String packageType) {
        if (packageType == null) return 1;
        return switch (packageType.toUpperCase(Locale.ROOT)) {
            case "EXCLUSIVE" -> 6;
            case "PLATINUM", "PREMIUM" -> 3;
            case "GOLD" -> 2;
            case "SILVER" -> 1;
            case "SPECIAL" -> 0;
            default -> 1;
        };
    }

    /**
     * Which booth types a package may take: the premium front row is for Exclusive, Platinum and
     * Premium only; corner and standard booths are open to every package.
     */
    static java.util.Set<Booth.Type> allowedTypesFor(String packageType) {
        String t = packageType == null ? "" : packageType.toUpperCase(Locale.ROOT);
        return switch (t) {
            case "EXCLUSIVE", "PLATINUM", "PREMIUM" -> java.util.EnumSet.allOf(Booth.Type.class);
            default -> java.util.EnumSet.of(Booth.Type.CORNER, Booth.Type.STANDARD);
        };
    }
}
