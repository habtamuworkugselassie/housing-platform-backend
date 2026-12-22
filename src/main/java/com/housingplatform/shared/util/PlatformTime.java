package com.housingplatform.shared.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * The platform's one rule about time (the owner, 2026-12-22).
 *
 * <p>A moment is kept and computed in UTC: every {@code LocalDateTime} in an entity is UTC, and the
 * JVM runs in UTC ({@code HousingPlatformApplication}). It leaves the server marked as UTC ({@code
 * 2026-12-22T16:47:38Z}, see {@code TimeJsonConfig}), and the website and the app show it in the
 * reader's own device time. Where the server itself writes a time for a person (an email, a PDF, a
 * text message) it cannot know the reader's device, so it writes Addis Ababa time: use {@link
 * #inAddis}. "Today" for a document or a deadline is the day in Addis Ababa: {@link #today}.
 */
public final class PlatformTime {

    /** Where the business is: East Africa Time, UTC+3, no daylight saving. */
    public static final ZoneId ADDIS = ZoneId.of("Africa/Addis_Ababa");

    private PlatformTime() {}

    /**
     * The day it is in Addis Ababa. Between midnight and 03:00 there, UTC is still on yesterday.
     */
    public static LocalDate today() {
        return LocalDate.now(ADDIS);
    }

    /** A stored (UTC) moment as the clock in Addis Ababa reads it, for text the server writes. */
    public static LocalDateTime inAddis(LocalDateTime utc) {
        return utc == null
                ? null
                : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(ADDIS).toLocalDateTime();
    }
}
