package com.housingplatform.reservation.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.reservation.domain.Booth;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.repository.BoothRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDPageContentStream.AppendMode;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * Fills the exhibitor participation agreement (English or Amharic edition) with a reservation's
 * details: the parties, the booths held, the price breakdown and the payment schedule, and marks
 * the booths on the floor plan on page 2. The blank template PDFs stay the single source of the
 * layout; this class only writes into their blanks, so the printed contract looks exactly like the
 * one the team hands out.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AgreementPdfService {

    private static final String TEMPLATES = "outreach/attachments/";
    private static final String FONT = "agreement/fonts/NotoSansEthiopic-Regular.ttf";
    private static final float PAGE_H = 841.92f;
    private static final float VALUE_X = 123f;
    private static final BigDecimal VAT_RATE = new BigDecimal("0.15");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final BoothRepository booths;
    private final ObjectMapper objectMapper;

    @Value("${app.reservation.deposit-percent:30}")
    private int depositPercent;

    /** Row positions on page 1 (the "bottom" of each label line, from the page top). */
    private record Layout(
            String template,
            String boothMap,
            float agreementNoX,
            float agreementNoBottom,
            float dateX,
            float dateBottom,
            float company,
            float tradeName,
            float address,
            float contact,
            float position,
            float phone,
            float email,
            float tin,
            float boothNo,
            float hall,
            float row,
            float size,
            float dimension,
            float typeBoxTop,
            float[] typeBoxX, // standard, corner, premium, raw
            float rate,
            float area,
            float subtotal,
            float vatPercentX,
            float vat,
            float total,
            float firstPctX,
            float secondPctX, // 0 when the edition has no second-payment field
            float finalDateX,
            float scheduleBottom,
            float[] tableRowBottoms, // page 2 allocation record, rows 1..5
            float[] tableColX, // booth id, hall/row, type, size, price
            float totalAreaX,
            float totalValueX,
            float totalsBottom) {}

    private static final Layout EN =
            new Layout(
                    "agreement-en.pdf",
                    "agreement/booths-en.json",
                    452f,
                    100.5f,
                    413f,
                    117.7f,
                    172.5f,
                    187.5f,
                    202.5f,
                    216.7f,
                    231.7f,
                    246.7f,
                    261.0f,
                    276.0f,
                    331.5f,
                    345.7f,
                    360.7f,
                    375.0f,
                    390.0f,
                    394.9f,
                    new float[] {97.1f, 152.6f, 199.1f, 40.9f},
                    474.0f,
                    489.0f,
                    503.2f,
                    62f,
                    518.3f,
                    532.5f,
                    89f,
                    164f,
                    227f,
                    556.5f,
                    new float[] {472.9f, 496.9f, 521.7f, 545.7f, 570.4f},
                    new float[] {92f, 175f, 270f, 400f, 470f},
                    126f,
                    398f,
                    597.7f);

    private static final Layout AM =
            new Layout(
                    "agreement-am.pdf",
                    "agreement/booths-am.json",
                    446f,
                    94.5f,
                    406f,
                    115.5f,
                    177.8f,
                    195.8f,
                    213.8f,
                    231.8f,
                    250.5f,
                    268.5f,
                    286.5f,
                    304.5f,
                    365.3f,
                    383.3f,
                    401.3f,
                    419.3f,
                    437.3f,
                    443.6f,
                    new float[] {89.6f, 133.1f, 179.6f, 227.6f},
                    513.8f,
                    531.8f,
                    549.8f,
                    57f,
                    567.9f,
                    585.8f,
                    121f,
                    0f,
                    190f,
                    613.5f,
                    new float[] {466.2f, 490.2f, 515.0f, 539.0f, 563.7f},
                    new float[] {92f, 180f, 290f, 410f, 483f},
                    116f,
                    378f,
                    594.8f);

    /** The filled agreement as PDF bytes; {@code am} picks the Amharic edition. */
    public byte[] render(SponsorshipReservation r, boolean am) {
        Layout l = am ? AM : EN;
        try (InputStream in = new ClassPathResource(TEMPLATES + l.template()).getInputStream();
                PDDocument doc = Loader.loadPDF(in.readAllBytes())) {
            PDFont font;
            try (InputStream f = new ClassPathResource(FONT).getInputStream()) {
                font = PDType0Font.load(doc, f, true);
            }
            List<Booth> held =
                    booths.findByReservationId(r.getId()).stream()
                            .sorted(Comparator.comparing(Booth::getCode))
                            .toList();
            fillPage1(doc, l, font, r, held, am);
            fillPage2(doc, l, font, r, held, am);
            addBenefitsAnnex(doc, font, r, am);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Could not render agreement for " + r.getReference(), e);
        }
    }

    private void fillPage1(
            PDDocument doc,
            Layout l,
            PDFont font,
            SponsorshipReservation r,
            List<Booth> held,
            boolean am)
            throws IOException {
        PDPage page = doc.getPage(0);
        try (PDPageContentStream cs =
                new PDPageContentStream(doc, page, AppendMode.APPEND, true, true)) {
            cs.setNonStrokingColor(0.09f, 0.06f, 0.31f);

            // Header
            text(cs, font, 8.5f, l.agreementNoX(), l.agreementNoBottom() - 2.2f, r.getReference());
            text(cs, font, 8.5f, l.dateX(), l.dateBottom() - 2.2f, DATE.format(today()));

            // 1. Exhibitor
            Organization org = r.getOrganization();
            text(cs, font, 8f, VALUE_X, l.company(), r.getCompany());
            if (org != null
                    && org.getName() != null
                    && !org.getName().equalsIgnoreCase(r.getCompany()))
                text(cs, font, 8f, VALUE_X, l.tradeName(), org.getName());
            text(cs, font, 8f, VALUE_X, l.address(), address(org));
            text(cs, font, 8f, VALUE_X, l.contact(), r.getContactName());
            text(cs, font, 8f, VALUE_X, l.phone(), r.getPhone());
            text(cs, font, 8f, VALUE_X, l.email(), r.getEmail());
            text(cs, font, 8f, VALUE_X, l.tin(), r.getTin());

            // 2. Booth
            int sqm = held.stream().mapToInt(Booth::getSizeSqm).sum();
            if (!held.isEmpty()) {
                text(
                        cs,
                        font,
                        8f,
                        VALUE_X,
                        l.boothNo(),
                        held.stream().map(Booth::getCode).collect(Collectors.joining(", ")));
                Set<String> blocks =
                        held.stream()
                                .map(Booth::getBlock)
                                .filter(b -> b != null && !b.isBlank())
                                .collect(Collectors.toCollection(LinkedHashSet::new));
                String hall = am ? "አዲስ ኢንተርናሽናል አዳራሽ" : "Addis International Hall";
                if (!blocks.isEmpty())
                    hall += (am ? " · ብሎክ " : " · Block ") + String.join(", ", blocks);
                text(cs, font, 8f, VALUE_X, l.hall(), hall);
                text(
                        cs,
                        font,
                        8f,
                        VALUE_X,
                        l.row(),
                        held.stream()
                                .map(b -> String.valueOf(b.getMapRow()))
                                .distinct()
                                .collect(Collectors.joining(", ")));
                text(cs, font, 8f, VALUE_X, l.size(), String.valueOf(sqm));
                if (held.size() == 1) {
                    int[] dim = dimension(held.get(0).getSizeSqm());
                    if (dim != null) {
                        text(cs, font, 8f, VALUE_X + 2, l.dimension(), String.valueOf(dim[0]));
                        text(cs, font, 8f, 203f, l.dimension(), String.valueOf(dim[1]));
                    }
                }
                Set<Booth.Type> types =
                        held.stream().map(Booth::getBoothType).collect(Collectors.toSet());
                if (types.contains(Booth.Type.STANDARD))
                    tick(cs, font, l.typeBoxX()[0], l.typeBoxTop());
                if (types.contains(Booth.Type.CORNER))
                    tick(cs, font, l.typeBoxX()[1], l.typeBoxTop());
                if (types.contains(Booth.Type.PREMIUM))
                    tick(cs, font, l.typeBoxX()[2], l.typeBoxTop());
            } else if (r.getPackageName() != null) {
                // Packages without floor space (special participants) still name what was reserved.
                text(cs, font, 8f, VALUE_X, l.hall(), r.getPackageName());
            }

            // 3. Payment
            BigDecimal amount = r.getAmount() == null ? BigDecimal.ZERO : r.getAmount();
            if (sqm > 0) {
                text(
                        cs,
                        font,
                        8f,
                        VALUE_X,
                        l.rate(),
                        money(amount.divide(BigDecimal.valueOf(sqm), 0, RoundingMode.HALF_UP)));
                text(cs, font, 8f, VALUE_X, l.area(), String.valueOf(sqm));
            }
            BigDecimal vat = amount.multiply(VAT_RATE).setScale(0, RoundingMode.HALF_UP);
            text(cs, font, 8f, VALUE_X, l.subtotal(), money(amount));
            text(cs, font, 8f, l.vatPercentX(), l.vat(), "15");
            text(cs, font, 8f, VALUE_X, l.vat(), money(vat));
            text(cs, font, 8f, VALUE_X, l.total(), money(amount.add(vat)));

            int first = Math.max(1, Math.min(100, depositPercent));
            text(cs, font, 8f, l.firstPctX(), l.scheduleBottom(), String.valueOf(first));
            if (l.secondPctX() > 0)
                text(cs, font, 8f, l.secondPctX(), l.scheduleBottom(), String.valueOf(100 - first));
            if (r.getPaymentDueAt() != null)
                text(
                        cs,
                        font,
                        8f,
                        l.finalDateX(),
                        l.scheduleBottom(),
                        DATE.format(r.getPaymentDueAt().toLocalDate()));

            // 5. Included benefits only has room for two lines; the full list is Annex A.
            cs.setNonStrokingColor(0.42f, 0.36f, 0.6f);
            text(
                    cs,
                    font,
                    7f,
                    296f,
                    am ? 641f : 618f,
                    am
                            ? "ሙሉ የጥቅሞች ዝርዝር፦ አባሪ ሀ (ገጽ 3)፤ የዚህ ስምምነት አካል ነው።"
                            : "Full list of benefits: Annex A (page 3), which forms part of this Agreement.");
        }
    }

    private static final float ANNEX_LEFT = 48f;
    private static final float ANNEX_RIGHT = 547f;

    /**
     * Annex A: every benefit the package carries, from the package record (Amharic edition when one
     * is kept), plus the financing-partner benefits promised to banks and insurers in the outreach
     * campaign, so the signed document names exactly what a sponsor gets.
     */
    private void addBenefitsAnnex(PDDocument doc, PDFont font, SponsorshipReservation r, boolean am)
            throws IOException {
        PDPage page = new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4);
        doc.addPage(page);
        String pkgName = r.getPackageName() != null ? r.getPackageName() : "";
        String featuresText =
                r.getSponsorship() == null
                        ? null
                        : (am
                                        && r.getSponsorship().getFeaturesAm() != null
                                        && !r.getSponsorship().getFeaturesAm().isBlank()
                                ? r.getSponsorship().getFeaturesAm()
                                : r.getSponsorship().getFeatures());
        List<String> features =
                featuresText == null
                        ? List.of()
                        : java.util.Arrays.stream(featuresText.split(";"))
                                .map(String::trim)
                                .filter(x -> !x.isEmpty())
                                .toList();
        Organization org = r.getOrganization();
        boolean financial =
                org != null
                        && org.getType() != null
                        && (org.getType() == Organization.OrganizationType.BANK
                                || org.getType() == Organization.OrganizationType.INSURANCE);

        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            // Header band
            cs.setNonStrokingColor(0.09f, 0.06f, 0.31f);
            cs.addRect(0, PAGE_H - 70, 595f, 70);
            cs.fill();
            cs.setNonStrokingColor(1f, 1f, 1f);
            text(
                    cs,
                    font,
                    15f,
                    ANNEX_LEFT,
                    38f,
                    am ? "አባሪ ሀ — የስፖንሰርሺፕ ጥቅሞች" : "ANNEX A — SPONSORSHIP BENEFITS");
            text(
                    cs,
                    font,
                    8.5f,
                    ANNEX_LEFT,
                    56f,
                    "Ethio Build Connect Expo · "
                            + (am ? "የተሳታፊ ድርጅት የውል ስምምነት" : "Exhibitor Participation Agreement")
                            + " "
                            + r.getReference());

            float y = 100f;
            cs.setNonStrokingColor(0.09f, 0.06f, 0.31f);
            y =
                    line(
                            cs,
                            font,
                            10f,
                            y,
                            (am ? "ድርጅት፦ " : "Organization: ")
                                    + (r.getCompany() == null ? "" : r.getCompany()));
            y =
                    line(
                            cs,
                            font,
                            10f,
                            y,
                            (am ? "ጥቅል፦ " : "Package: ")
                                    + pkgName
                                    + " · "
                                    + money(r.getAmount())
                                    + " ETB"
                                    + (am ? " (ተ.እ.ታ. ሳይጨምር)" : " (excl. VAT)"));
            y += 8;

            y =
                    heading(
                            cs,
                            font,
                            y,
                            am ? "1. በጥቅሉ የተካተቱ ጥቅሞች" : "1. Benefits included in the package");
            if (features.isEmpty()) {
                y =
                        bullet(
                                cs,
                                font,
                                y,
                                am
                                        ? "በስፖንሰርሺፕ ፓኬጆች ሰነድ መሠረት።"
                                        : "As set out in the sponsorship packages sheet.");
            }
            for (String f : features) y = bullet(cs, font, y, f);
            y += 6;

            if (financial) {
                y =
                        heading(
                                cs,
                                font,
                                y,
                                am
                                        ? "2. ለባንኮችና ለፋይናንስ ተቋማት ተጨማሪ ጥቅሞች"
                                        : "2. Additional benefits for banks and financial institutions");
                List<String> bank =
                        am
                                ? List.of(
                                        "በመድረኩ ላይ የሚፈጸሙ ክፍያዎች ሁሉ (የቦታ ማስያዣ፣ የንብረት ተቀማጭ፣ የአገልግሎት ክፍያዎች) ባንኩ በሚያቀርበው የክፍያ ውህደት በኩል እንዲስተናገዱ ይደረጋል።",
                                        "ለሪል እስቴት አልሚዎች፣ ለኮንትራክተሮች፣ ለአቅራቢዎችና ለገዥዎች የፋይናንስና የባንክ አገልግሎቶችን ለማቅረብ ሰፊ ዕድል፤ በዳያስፖራው ማህበረሰብ የሚፈጸሙ ግብይቶች በባንኩ በኩል ስለሚያልፉ የውጭ ምንዛሪ ገቢ ይጨምራል።",
                                        "የፋይናንስ ምርቶችዎ (የቤት ብድር፣ የግንባታ ፋይናንስ) በድረ ገፁና በመተግበሪያው ባሉ ተገቢ የንብረት ዝርዝሮች ሁሉ ላይ ይታያሉ፤ የብድር ማመልከቻዎች በቀጥታ ወደ ቡድንዎ ይተላለፋሉ።",
                                        "በኤግዚቢሽኑ ቦታ በድርጅትዎ ስም የተሰየመ የፋይናንስ ዴስክ/ዞን፤ ገንቢዎችና ገዥዎች በአንድ አዳራሽ ውስጥ ከባንክዎ ባለሙያዎች ጋር ይገናኛሉ።",
                                        "በገዥዎች ሴሚናር ፕሮግራም (የቤት ፋይናንስና የብድር አማራጮች) የንግግር ዕድል።",
                                        "ከኤግዚቢሽኑ በፊት በሚካሄደው የዳያስፖራ ገዥዎች ዘመቻ ውስጥ በጋራ ስም የሚዘጋጅ ይዘት።",
                                        "በድረ ገፁ፣ በመተግበሪያውና በስፍራው \"የፋይናንስ አጋር\" በሚል ዕውቅና፤ የኢንቨስትመንት መድረኩ ላይ የባንኩ ተሳትፎ።",
                                        "ከኤግዚቢሽኑ በኋላ ለ1 ዓመት በድረ ገፁ የሚቀጥል የፋይናንስ ምርቶች ታይነት።")
                                : List.of(
                                        "Payments on the platform (reservation deposits, property deposits, service fees) are handled through the payment integration the bank provides.",
                                        "Wide scope to offer financing and banking services to real estate developers, contractors, suppliers and buyers; diaspora transactions pass through the bank and raise its foreign exchange earnings.",
                                        "The bank's financing products (mortgages, construction finance) shown on every eligible property listing on the website and app, with applications routed directly to the bank's team.",
                                        "A branded financing desk/zone at the expo, where developers and buyers meet the bank's officers in the same hall.",
                                        "A speaking slot in the buyer seminar programme (home financing and loan options).",
                                        "Co-branded content in the diaspora buyer campaign that runs ahead of the expo.",
                                        "Recognition as \"financing partner\" on the website, the app and at the venue, and a seat for the bank at the investment forum.",
                                        "Continued visibility of the bank's financing products on the website for one year after the expo.");
                for (String b : bank) y = bullet(cs, font, y, b);
                y += 6;
            }

            cs.setNonStrokingColor(0.3f, 0.3f, 0.3f);
            y =
                    line(
                            cs,
                            font,
                            7.5f,
                            y,
                            am
                                    ? "ይህ አባሪ የስምምነቱ አካል ነው (አንቀጽ 4.1)። የጥቅሞቹ አተገባበር ዝርዝር ከአዘጋጁ ጋር በጽሑፍ ይስማማል።"
                                    : "This Annex forms part of the Agreement (clause 4.1). Delivery details of each benefit are agreed with the Organizer in writing.");
            y += 14;
            cs.setNonStrokingColor(0.09f, 0.06f, 0.31f);
            line(
                    cs,
                    font,
                    8f,
                    y,
                    (am
                            ? "ፊርማ (Initials)፦ ተሳታፊ ________    አዘጋጅ ________"
                            : "Initials: Exhibitor ________    Organizer ________"));

            // Footer like the other pages
            cs.setNonStrokingColor(0.42f, 0.36f, 0.6f);
            text(
                    cs,
                    font,
                    7f,
                    ANNEX_LEFT,
                    812f,
                    "+251 913 50 40 97 / +251 940 85 15 72 · ethiobuildconnectexpo@gmail.com · ethiobuildconnect.et");
            text(cs, font, 7f, 470f, 812f, am ? "አባሪ ሀ · ገጽ 3" : "Annex A · Page 3");
        }
    }

    private static float heading(PDPageContentStream cs, PDFont font, float y, String s)
            throws IOException {
        cs.setNonStrokingColor(0.09f, 0.06f, 0.31f);
        // Band from y-4 to y+14 (page-top coordinates); the baseline sits 5pt above its bottom.
        cs.addRect(ANNEX_LEFT, PAGE_H - y - 14, ANNEX_RIGHT - ANNEX_LEFT, 18);
        cs.fill();
        cs.setNonStrokingColor(1f, 1f, 1f);
        text(cs, font, 9f, ANNEX_LEFT + 6, y + 10.5f, s);
        cs.setNonStrokingColor(0.12f, 0.1f, 0.2f);
        return y + 26;
    }

    private static float bullet(PDPageContentStream cs, PDFont font, float y, String s)
            throws IOException {
        text(cs, font, 9f, ANNEX_LEFT + 4, y + 7, "•");
        for (String ln : wrap(font, 9f, s, ANNEX_RIGHT - ANNEX_LEFT - 18)) {
            text(cs, font, 9f, ANNEX_LEFT + 14, y + 7, ln);
            y += 12.5f;
        }
        return y + 1.5f;
    }

    private static float line(PDPageContentStream cs, PDFont font, float size, float y, String s)
            throws IOException {
        for (String ln : wrap(font, size, s, ANNEX_RIGHT - ANNEX_LEFT)) {
            text(cs, font, size, ANNEX_LEFT, y + size * 0.8f, ln);
            y += size * 1.45f;
        }
        return y;
    }

    /** Greedy word wrap measured with the embedded font. */
    private static List<String> wrap(PDFont font, float size, String s, float width)
            throws IOException {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : sanitize(font, s).split("\\s+")) {
            String probe = cur.length() == 0 ? w : cur + " " + w;
            if (font.getStringWidth(probe) / 1000f * size > width && cur.length() > 0) {
                out.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                cur = new StringBuilder(probe);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /**
     * Page 2: the allocation record (one line per booth, the package price split by area) and the
     * booths highlighted on the floor plan.
     */
    private void fillPage2(
            PDDocument doc,
            Layout l,
            PDFont font,
            SponsorshipReservation r,
            List<Booth> held,
            boolean am)
            throws IOException {
        if (held.isEmpty() || doc.getNumberOfPages() < 2) return;
        Map<String, List<Float>> map;
        try (InputStream in = new ClassPathResource(l.boothMap()).getInputStream()) {
            map = objectMapper.readValue(in, new TypeReference<>() {});
        }
        PDPage page = doc.getPage(1);
        BigDecimal amount = r.getAmount() == null ? BigDecimal.ZERO : r.getAmount();
        int sqm = held.stream().mapToInt(Booth::getSizeSqm).sum();
        try (PDPageContentStream cs =
                new PDPageContentStream(doc, page, AppendMode.APPEND, true, true)) {
            cs.setNonStrokingColor(0.09f, 0.06f, 0.31f);
            // The record has five lines; a bigger allocation shares the last line.
            int rows = l.tableRowBottoms().length;
            List<List<Booth>> lines = new ArrayList<>();
            for (int i = 0; i < held.size(); i++) {
                if (i < rows - 1 || held.size() <= rows) lines.add(List.of(held.get(i)));
                else if (lines.size() < rows) lines.add(new ArrayList<>(List.of(held.get(i))));
                else lines.get(rows - 1).add(held.get(i));
            }
            BigDecimal allocated = BigDecimal.ZERO;
            for (int i = 0; i < lines.size(); i++) {
                List<Booth> group = lines.get(i);
                float y = l.tableRowBottoms()[i];
                int groupSqm = group.stream().mapToInt(Booth::getSizeSqm).sum();
                BigDecimal price;
                if (i == lines.size() - 1) price = amount.subtract(allocated);
                else {
                    price =
                            sqm == 0
                                    ? BigDecimal.ZERO
                                    : amount.multiply(BigDecimal.valueOf(groupSqm))
                                            .divide(
                                                    BigDecimal.valueOf(sqm),
                                                    0,
                                                    RoundingMode.HALF_UP);
                    allocated = allocated.add(price);
                }
                text(
                        cs,
                        font,
                        7.5f,
                        l.tableColX()[0],
                        y,
                        group.stream().map(Booth::getCode).collect(Collectors.joining(", ")));
                text(
                        cs,
                        font,
                        7.5f,
                        l.tableColX()[1],
                        y,
                        (am ? "ብሎክ " : "Block ")
                                + group.stream()
                                        .map(Booth::getBlock)
                                        .distinct()
                                        .collect(Collectors.joining(", "))
                                + (am ? " · ረድፍ " : " · Row ")
                                + group.stream()
                                        .map(b -> String.valueOf(b.getMapRow()))
                                        .distinct()
                                        .collect(Collectors.joining(", ")));
                text(
                        cs,
                        font,
                        7.5f,
                        l.tableColX()[2],
                        y,
                        group.stream()
                                .map(b -> typeLabel(b.getBoothType(), am))
                                .distinct()
                                .collect(Collectors.joining(", ")));
                text(cs, font, 7.5f, l.tableColX()[3], y, String.valueOf(groupSqm));
                text(cs, font, 7.5f, l.tableColX()[4], y, money(price));
            }
            text(cs, font, 8f, l.totalAreaX(), l.totalsBottom(), String.valueOf(sqm));
            text(cs, font, 8f, l.totalValueX(), l.totalsBottom(), money(amount));

            // Highlight on the plan: a translucent gold wash over each booth, labels stay readable.
            PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
            gs.setNonStrokingAlphaConstant(0.45f);
            cs.setGraphicsStateParameters(gs);
            cs.setNonStrokingColor(0.98f, 0.75f, 0.25f);
            for (Booth b : held) {
                List<Float> box = map.get(b.getCode().toUpperCase());
                if (box == null) continue;
                float x0 = box.get(0) - 3.5f, top = box.get(1) - 3.5f;
                float w = box.get(2) - box.get(0) + 7f, h = box.get(3) - box.get(1) + 7f;
                cs.addRect(x0, PAGE_H - top - h, w, h);
                cs.fill();
            }
        }
    }

    private static String typeLabel(Booth.Type t, boolean am) {
        if (t == null) return "";
        return switch (t) {
            case STANDARD -> am ? "መደበኛ" : "Standard";
            case CORNER -> am ? "የማዕዘን" : "Corner";
            case PREMIUM -> am ? "ፕሪሚየም" : "Premium";
        };
    }

    private static void text(
            PDPageContentStream cs, PDFont font, float size, float x, float bottom, String value)
            throws IOException {
        if (value == null || value.isBlank()) return;
        String v = sanitize(font, value.trim());
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, PAGE_H - bottom + 1.6f);
        cs.showText(v);
        cs.endText();
    }

    private static void tick(PDPageContentStream cs, PDFont font, float boxX, float boxTop)
            throws IOException {
        cs.beginText();
        cs.setFont(font, 8f);
        cs.newLineAtOffset(boxX + 1.6f, PAGE_H - boxTop - 7.6f);
        cs.showText("X");
        cs.endText();
    }

    /** Drops characters the font cannot draw (emoji, rare symbols) instead of failing the PDF. */
    private static String sanitize(PDFont font, String s) {
        StringBuilder sb = new StringBuilder(s.length());
        // Noto Sans Ethiopic has no superscript two; keep the unit readable.
        s = s.replace("m²", "sq m").replace("²", "2");
        s.codePoints()
                .forEach(
                        cp -> {
                            String ch = new String(Character.toChars(cp));
                            try {
                                font.encode(ch);
                                sb.append(ch);
                            } catch (Exception e) {
                                sb.append(Character.isWhitespace(cp) ? " " : "");
                            }
                        });
        return sb.toString();
    }

    private static String address(Organization org) {
        if (org == null) return null;
        List<String> parts = new ArrayList<>();
        if (org.getAddress() != null && !org.getAddress().isBlank())
            parts.add(org.getAddress().trim());
        if (org.getCity() != null && !org.getCity().isBlank()) parts.add(org.getCity().trim());
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    /** The stand's footprint for the usual booth sizes: 9 = 3 × 3, 18 = 6 × 3, 36 = 6 × 6. */
    static int[] dimension(int sqm) {
        return switch (sqm) {
            case 9 -> new int[] {3, 3};
            case 12 -> new int[] {4, 3};
            case 18 -> new int[] {6, 3};
            case 36 -> new int[] {6, 6};
            default -> null;
        };
    }

    private static String money(BigDecimal v) {
        return ReservationMailService.money(v);
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Africa/Addis_Ababa"));
    }
}
