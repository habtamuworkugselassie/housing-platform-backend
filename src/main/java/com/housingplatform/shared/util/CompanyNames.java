package com.housingplatform.shared.util;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Tells whether two spellings name the same company. Lists typed by hand say "Merit Properties",
 * "MERIT PROPERTIES P.L.C." and "Merit Propertis PLC" for one company; an exact comparison treats
 * those as three.
 *
 * <p>The comparison ignores case, punctuation, "&amp;" against "and", and the legal form (PLC,
 * Private Limited Company, Share Company, ኃ.የተ.የግ.ማ …); it then allows for a typing mistake in
 * proportion to the length of the name, and for the words coming in another order.
 */
public final class CompanyNames {

    /** At or above this, two names are taken to be the same company. */
    public static final double SAME = 0.88;

    private static final Set<String> LEGAL_FORM =
            Set.of(
                    "plc",
                    "pvt",
                    "private",
                    "limited",
                    "ltd",
                    "company",
                    "co",
                    "corp",
                    "corporation",
                    "inc",
                    "llc",
                    "sc",
                    "share",
                    "the",
                    "ethiopia",
                    "et",
                    "ኃየተየግማ",
                    "ኃየተየግማህበር",
                    "ኃላየተየግማ",
                    "ኃላየተየግማህበር",
                    "አማ",
                    "አክሲዮን",
                    "ማህበር");

    private CompanyNames() {}

    /**
     * The name reduced to what identifies the company: lower case, no punctuation, no legal form.
     */
    public static String key(String name) {
        if (name == null) return "";
        String s = name.toLowerCase(Locale.ROOT).replace("&", " and ");
        // Dotted abbreviations are one word: "P.L.C." -> "plc", "ኃ.የተ.የግ.ማ" -> "ኃየተየግማ".
        s =
                s.replaceAll("(?<=\\p{L})[./](?=\\p{L})", "")
                        .replaceAll("[^\\p{L}\\p{N}]+", " ")
                        .trim();
        String kept =
                Arrays.stream(s.split(" "))
                        .filter(w -> !w.isEmpty() && !LEGAL_FORM.contains(w))
                        .collect(Collectors.joining(" "));
        // A name made only of such words ("The Company PLC") keeps them rather than vanish.
        return kept.isEmpty() ? s : kept;
    }

    /** 1.0 for the same company name, falling towards 0 as the spellings drift apart. */
    public static double similarity(String a, String b) {
        String ka = key(a);
        String kb = key(b);
        if (ka.isEmpty() || kb.isEmpty()) return 0;
        if (ka.equals(kb)) return 1;
        String sa = sorted(ka);
        String sb = sorted(kb);
        if (sa.equals(sb)) return 0.99; // the same words in another order
        double best = Math.max(ratio(ka, kb), ratio(sa, sb));
        // "and" dropped or added, spaces lost: compare with the spaces out as well.
        best =
                Math.max(
                        best,
                        ratio(
                                ka.replace(" and ", " ").replace(" ", ""),
                                kb.replace(" and ", " ").replace(" ", "")));
        // Very short names differ by one letter and are other companies (Abay, Awash): be strict.
        int shortest = Math.min(ka.replace(" ", "").length(), kb.replace(" ", "").length());
        return shortest < 6 ? Math.min(best, 0.8) : best;
    }

    public static boolean same(String a, String b) {
        return similarity(a, b) >= SAME;
    }

    private static String sorted(String key) {
        return String.join(" ", new TreeSet<>(Arrays.asList(key.split(" "))));
    }

    private static double ratio(String a, String b) {
        int max = Math.max(a.length(), b.length());
        return max == 0 ? 1 : 1.0 - (double) distance(a, b) / max;
    }

    /** Edit distance where swapping two neighbouring letters counts as one mistake. */
    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                d[i][j] =
                        Math.min(
                                Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost);
                if (i > 1
                        && j > 1
                        && a.charAt(i - 1) == b.charAt(j - 2)
                        && a.charAt(i - 2) == b.charAt(j - 1)) {
                    d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
                }
            }
        }
        return d[a.length()][b.length()];
    }
}
