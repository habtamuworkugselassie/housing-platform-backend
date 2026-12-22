package com.housingplatform.shared.service;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The days the Expo is on, and every way the site writes them. The two dates are a setting a super
 * admin edits ({@link ExpoDatesService}); nothing else may spell the date out. A text that names
 * the date holds a placeholder from {@link #placeholders()} and is filled with {@link #fill}.
 */
public record ExpoDates(LocalDate start, LocalDate end) {

    private static final String[] ETHIOPIAN_MONTHS = {
        "Meskerem",
        "Tikimt",
        "Hidar",
        "Tahsas",
        "Tir",
        "Yekatit",
        "Megabit",
        "Miyazya",
        "Ginbot",
        "Sene",
        "Hamle",
        "Nehase",
        "Pagume"
    };
    private static final String[] ETHIOPIAN_MONTHS_AM = {
        "መስከረም", "ጥቅምት", "ኅዳር", "ታኅሣሥ", "ጥር", "የካቲት", "መጋቢት", "ሚያዝያ", "ግንቦት", "ሰኔ", "ሐምሌ", "ነሐሴ",
        "ጳጉሜ"
    };
    private static final String[] MONTHS_AM = {
        "ጃንዋሪ", "ፌብሩዋሪ", "ማርች", "ኤፕሪል", "ሜይ", "ጁን", "ጁላይ", "ኦገስት", "ሴፕቴምበር", "ኦክቶበር", "ኖቬምበር",
        "ዲሴምበር"
    };

    public ExpoDates {
        if (start == null || end == null || end.isBefore(start)) {
            throw new IllegalArgumentException("The Expo must end on or after the day it starts");
        }
    }

    /** A date in the Ethiopian calendar. */
    public record Ethiopian(int year, int month, int day) {}

    public static Ethiopian ethiopian(LocalDate date) {
        long days = date.toEpochDay() + 2440588L - 1723856L;
        long r = Math.floorMod(days, 1461L);
        long n = (r % 365) + 365 * (r / 1460);
        int year = (int) (4 * Math.floorDiv(days, 1461L) + r / 365 - r / 1460);
        return new Ethiopian(year, (int) (n / 30) + 1, (int) (n % 30) + 1);
    }

    /** 9–13 January 2027 */
    public String dates() {
        return range(true, TextStyle.FULL);
    }

    /** 9–13 January */
    public String datesShort() {
        return range(false, TextStyle.FULL);
    }

    /** 9–13 Jan 2027 */
    public String datesAbbr() {
        return range(true, TextStyle.SHORT);
    }

    /** January */
    public String month() {
        return monthName(start, TextStyle.FULL);
    }

    /** Tir 01–05, 2019 E.C. */
    public String ethiopianDates() {
        return ethiopianRange(ETHIOPIAN_MONTHS, true) + " E.C.";
    }

    /** ጃንዋሪ 9–13, 2027 */
    public String datesAm() {
        String a = MONTHS_AM[start.getMonthValue() - 1] + " " + start.getDayOfMonth();
        if (start.getYear() != end.getYear()) {
            return a
                    + ", "
                    + start.getYear()
                    + " – "
                    + monthAm(end)
                    + " "
                    + end.getDayOfMonth()
                    + ", "
                    + end.getYear();
        }
        String b =
                start.getMonth() == end.getMonth()
                        ? "–" + end.getDayOfMonth()
                        : " – " + monthAm(end) + " " + end.getDayOfMonth();
        return a + b + ", " + end.getYear();
    }

    /** ከጃንዋሪ 9 እስከ 13 ቀን 2027 */
    public String fromToAm() {
        String to =
                start.getMonth() == end.getMonth() && start.getYear() == end.getYear()
                        ? String.valueOf(end.getDayOfMonth())
                        : monthAm(end) + " " + end.getDayOfMonth();
        return "ከ"
                + monthAm(start)
                + " "
                + start.getDayOfMonth()
                + " እስከ "
                + to
                + " ቀን "
                + end.getYear();
    }

    /** ጃንዋሪ */
    public String monthAm() {
        return monthAm(start);
    }

    /** ጥር 01–05, 2019 ዓ.ም */
    public String ethiopianDatesAm() {
        return ethiopianRange(ETHIOPIAN_MONTHS_AM, true) + " ዓ.ም";
    }

    /** ጥር 01–05 */
    public String ethiopianDatesShortAm() {
        return ethiopianRange(ETHIOPIAN_MONTHS_AM, false);
    }

    /** ከጥር 1 እስከ 5 ቀን 2019 ዓ.ም */
    public String ethiopianFromToAm() {
        Ethiopian a = ethiopian(start);
        Ethiopian b = ethiopian(end);
        String to =
                a.month() == b.month() && a.year() == b.year()
                        ? String.valueOf(b.day())
                        : ETHIOPIAN_MONTHS_AM[b.month() - 1] + " " + b.day();
        return "ከ"
                + ETHIOPIAN_MONTHS_AM[a.month() - 1]
                + " "
                + a.day()
                + " እስከ "
                + to
                + " ቀን "
                + b.year()
                + " ዓ.ም";
    }

    /** ጥር */
    public String ethiopianMonthAm() {
        return ETHIOPIAN_MONTHS_AM[ethiopian(start).month() - 1];
    }

    /**
     * Every written form by its placeholder name. The website and the app receive the same names,
     * so a new form is added here only.
     */
    public Map<String, String> placeholders() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("expo_dates", dates());
        v.put("expo_dates_short", datesShort());
        v.put("expo_dates_abbr", datesAbbr());
        v.put("expo_month", month());
        v.put("expo_ethiopian_dates", ethiopianDates());
        v.put("expo_dates_am", datesAm());
        v.put("expo_from_to_am", fromToAm());
        v.put("expo_month_am", monthAm());
        v.put("expo_ethiopian_dates_am", ethiopianDatesAm());
        v.put("expo_ethiopian_dates_short_am", ethiopianDatesShortAm());
        v.put("expo_ethiopian_from_to_am", ethiopianFromToAm());
        v.put("expo_ethiopian_month_am", ethiopianMonthAm());
        return v;
    }

    /** Replaces each {{placeholder}} of {@link #placeholders()} in a text. */
    public String fill(String text) {
        if (text == null || !text.contains("{{expo_")) return text;
        String out = text;
        for (Map.Entry<String, String> e : placeholders().entrySet()) {
            out = out.replace("{{" + e.getKey() + "}}", e.getValue());
        }
        return out;
    }

    private String range(boolean withYear, TextStyle style) {
        boolean sameYear = start.getYear() == end.getYear();
        String tail = withYear ? " " + end.getYear() : "";
        if (sameYear && start.getMonth() == end.getMonth()) {
            String days =
                    start.equals(end)
                            ? String.valueOf(start.getDayOfMonth())
                            : start.getDayOfMonth() + "–" + end.getDayOfMonth();
            return days + " " + monthName(end, style) + tail;
        }
        String first = start.getDayOfMonth() + " " + monthName(start, style);
        if (!sameYear && withYear) first += " " + start.getYear();
        return first + " – " + end.getDayOfMonth() + " " + monthName(end, style) + tail;
    }

    private String ethiopianRange(String[] months, boolean withYear) {
        Ethiopian a = ethiopian(start);
        Ethiopian b = ethiopian(end);
        String tail = withYear ? ", " + b.year() : "";
        String first = months[a.month() - 1] + " " + two(a.day());
        if (a.year() == b.year() && a.month() == b.month()) {
            return (a.day() == b.day() ? first : first + "–" + two(b.day())) + tail;
        }
        if (a.year() != b.year() && withYear) first += ", " + a.year();
        return first + " – " + months[b.month() - 1] + " " + two(b.day()) + tail;
    }

    private static String two(int day) {
        return day < 10 ? "0" + day : String.valueOf(day);
    }

    private static String monthName(LocalDate d, TextStyle style) {
        return d.getMonth().getDisplayName(style, Locale.ENGLISH);
    }

    private static String monthAm(LocalDate d) {
        return MONTHS_AM[d.getMonthValue() - 1];
    }
}
