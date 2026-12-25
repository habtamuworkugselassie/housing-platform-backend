package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.dto.EtradeBusinessDetails;
import com.housingplatform.admin.service.EtradeRecordPdf;
import com.housingplatform.shared.util.PlatformTime;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class EtradeRecordPdfImpl implements EtradeRecordPdf {

    // The font the agreement uses: it has both Latin and Ethiopic letters.
    private static final String FONT = "agreement/fonts/NotoSansEthiopic-Regular.ttf";
    private static final float LEFT = 56;
    private static final float WIDTH = PDRectangle.A4.getWidth() - 2 * LEFT;

    @Override
    public byte[] write(EtradeBusinessDetails d, boolean licences) {
        List<String[]> lines = new ArrayList<>();
        lines.add(
                heading(
                        licences
                                ? "Business licences on eTrade"
                                : "Business registration on eTrade"));
        lines.add(
                small(
                        "Read from the Ministry of Trade's eTrade register on "
                                + PlatformTime.today()
                                + " (Addis Ababa). This page was written by Ethio Build Connect from"
                                + " that record; it is not a certificate, and it does not prove who"
                                + " owns the company or that its taxes are paid."));
        lines.add(row("TIN", d.tin()));
        lines.add(row("Registered name", d.businessName()));
        lines.add(row("Registered name (Amharic)", d.businessNameAmharic()));
        if (d.legalCondition() != null) {
            lines.add(row("Legal form", d.legalCondition().name()));
        }
        lines.add(row("Registration number", d.registrationNumber()));
        lines.add(
                row(
                        "Registered on",
                        d.registrationDate() != null
                                ? both(d.registrationDate(), d.registrationDateEthiopian())
                                : d.registrationDateRaw()));
        if (d.address() != null) {
            lines.add(row("Address", d.address().oneLine()));
        }
        if (d.paidUpCapital() != null) {
            lines.add(row("Paid-up capital", d.paidUpCapital().toPlainString() + " ETB"));
        }
        if (d.associates() != null && !d.associates().isEmpty()) {
            lines.add(
                    row(
                            "Managers",
                            d.associates().stream()
                                    .map(a -> a.name() != null ? a.name() : a.nameAmharic())
                                    .filter(n -> n != null && !n.isBlank())
                                    .collect(Collectors.joining(", "))));
        }
        if (licences && d.businesses() != null) {
            for (EtradeBusinessDetails.LicensedBusiness b : d.businesses()) {
                lines.add(heading("Licence " + nz(b.licenseNumber())));
                lines.add(row("Trade name", b.tradeName()));
                lines.add(row("Trade name (Amharic)", b.tradeNameAmharic()));
                lines.add(
                        row(
                                "Status today",
                                b.statusDescription() != null
                                        ? b.statusDescription()
                                        : b.licenseStatus() != null
                                                ? b.licenseStatus().name()
                                                : null));
                lines.add(
                        row(
                                "Renewed until",
                                b.renewedTo() != null
                                        ? both(b.renewedTo(), b.renewedToEthiopian())
                                        : b.renewedToRaw()));
                if (b.address() != null) {
                    lines.add(row("Address", b.address().oneLine()));
                }
                if (b.sectors() != null && !b.sectors().isEmpty()) {
                    lines.add(
                            row(
                                    "Sectors",
                                    b.sectors().stream()
                                            .map(
                                                    s ->
                                                            (s.code() != null ? s.code() + " " : "")
                                                                    + nz(s.description()))
                                            .collect(Collectors.joining("; "))));
                }
            }
        }
        lines.add(small("The same record: " + nz(d.sourceUrl())));

        try (PDDocument doc = new PDDocument();
                InputStream f = new ClassPathResource(FONT).getInputStream()) {
            PDFont font = PDType0Font.load(doc, f, true);
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            float y = PDRectangle.A4.getHeight() - 64;
            for (String[] line : lines) {
                if (line[1] == null || line[1].isBlank()) continue;
                float size = Float.parseFloat(line[0]);
                for (String part : wrap(font, size, line[1])) {
                    if (y < 64) {
                        cs.close();
                        page = new PDPage(PDRectangle.A4);
                        doc.addPage(page);
                        cs = new PDPageContentStream(doc, page);
                        y = PDRectangle.A4.getHeight() - 64;
                    }
                    cs.beginText();
                    cs.setFont(font, size);
                    cs.newLineAtOffset(LEFT, y);
                    cs.showText(part);
                    cs.endText();
                    y -= size * 1.5f;
                }
                y -= size > 12 ? 6 : 2;
            }
            cs.close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not write the eTrade record as a PDF", e);
        }
    }

    private static String[] heading(String s) {
        return new String[] {"15", s};
    }

    private static String[] small(String s) {
        return new String[] {"9", s};
    }

    private static String[] row(String label, String value) {
        return new String[] {"11", value == null || value.isBlank() ? null : label + ": " + value};
    }

    /** A day as the world writes it and as Ethiopia does, the way eTrade's own page shows it. */
    private static String both(java.time.LocalDate date, String ethiopian) {
        return ethiopian == null ? date.toString() : date + " (" + ethiopian + " E.C.)";
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** Greedy word wrap measured with the embedded font; letters the font lacks are left out. */
    private static List<String> wrap(PDFont font, float size, String s) throws IOException {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : drawable(font, s).split("\\s+")) {
            String probe = cur.length() == 0 ? w : cur + " " + w;
            if (font.getStringWidth(probe) / 1000f * size > WIDTH && cur.length() > 0) {
                out.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                cur = new StringBuilder(probe);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static String drawable(PDFont font, String s) {
        StringBuilder sb = new StringBuilder(s.length());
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
}
