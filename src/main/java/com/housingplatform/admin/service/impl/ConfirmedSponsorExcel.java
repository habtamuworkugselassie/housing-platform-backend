package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Company;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Offer;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Project;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.SeedFile;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.property.domain.Building;
import com.housingplatform.shared.exception.BusinessException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * The confirmed sponsors list as an Excel workbook. Three sheets: "Companies" (one row each),
 * "Offers" and "Projects" (rows that name their company by its key or its name). Column headings
 * are matched without regard to case, spaces or underscores, so "Sponsor tier" and "sponsorTier"
 * are the same column; an unknown column is ignored.
 */
final class ConfirmedSponsorExcel {

    static final String COMPANIES = "Companies";
    static final String OFFERS = "Offers";
    static final String PROJECTS = "Projects";
    static final String INSTRUCTIONS = "Instructions";
    static final String LISTS = "Lists";

    /** Dropdowns cover this many rows under the headings. */
    private static final int LAST_ROW = 1000;

    private static final String[] RESERVATION_STATUSES = {
        "REQUESTED", "AGREEMENT_SENT", "SIGNED", "DEPOSIT_PAID", "PAID"
    };

    static final List<String> COMPANY_COLUMNS =
            List.of(
                    "key",
                    "name",
                    "type",
                    "status",
                    "sponsorTier",
                    "reservationStatus",
                    "amount",
                    "amountPaid",
                    "booths",
                    "email",
                    "phones",
                    "website",
                    "address",
                    "city",
                    "country",
                    "description",
                    "facebookUrl",
                    "instagramUrl",
                    "linkedinUrl",
                    "twitterUrl",
                    "youtubeUrl");
    static final List<String> OFFER_COLUMNS =
            List.of("company", "category", "title", "description", "brand");
    static final List<String> PROJECT_COLUMNS =
            List.of(
                    "company",
                    "name",
                    "buildingType",
                    "status",
                    "totalFloors",
                    "totalUnits",
                    "address",
                    "city",
                    "description",
                    "amenities");

    private ConfirmedSponsorExcel() {}

    // ---------------------------------------------------------------- reading

    static SeedFile read(InputStream in) {
        try (Workbook wb = new XSSFWorkbook(in)) {
            Sheet companies = wb.getSheet(COMPANIES);
            if (companies == null) companies = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (companies == null) throw new BusinessException("The workbook has no sheets");
            SeedFile file = new SeedFile();
            Map<String, Company> byRef = new HashMap<>();
            for (Map<String, String> r : rows(companies)) {
                String at = COMPANIES + " row " + r.get("#");
                Company c = new Company();
                c.setName(required(r, "name", at));
                String key = r.get("key");
                c.setKey(key == null ? slug(c.getName()) : slug(key));
                c.setType(Organization.OrganizationType.fromValue(code(required(r, "type", at))));
                if (c.getType() == null)
                    throw bad(at, "type", r.get("type"), Organization.OrganizationType.values());
                c.setOrganizationStatus(
                        value(
                                Organization.OrganizationStatus.class,
                                r.get("status"),
                                at,
                                "status"));
                c.setSponsorTier(
                        value(
                                Sponsorship.SponsorshipType.class,
                                r.get("sponsortier"),
                                at,
                                "sponsorTier"));
                c.setReservationStatus(
                        r.get("reservationstatus") == null
                                ? null
                                : code(r.get("reservationstatus")));
                c.setAmount(number(r.get("amount"), at, "amount"));
                c.setAmount(number(r.get("amount"), at, "amount"));
                c.setAmountPaid(number(r.get("amountpaid"), at, "amountPaid"));
                c.setBooths(list(r.get("booths")));
                c.setPhones(list(r.get("phones")));
                c.setEmail(r.get("email"));
                c.setWebsite(r.get("website"));
                c.setAddress(r.get("address"));
                c.setCity(r.get("city"));
                c.setCountry(r.get("country"));
                c.setDescription(r.get("description"));
                c.setFacebookUrl(r.get("facebookurl"));
                c.setInstagramUrl(r.get("instagramurl"));
                c.setLinkedinUrl(r.get("linkedinurl"));
                c.setTwitterUrl(r.get("twitterurl"));
                c.setYoutubeUrl(r.get("youtubeurl"));
                if (byRef.put(c.getKey(), c) != null) {
                    throw new BusinessException(
                            at + ": the key \"" + c.getKey() + "\" is used twice");
                }
                byRef.put(c.getName().trim().toLowerCase(Locale.ROOT), c);
                file.getCompanies().add(c);
            }
            if (file.getCompanies().isEmpty()) {
                throw new BusinessException(
                        "The " + COMPANIES + " sheet has no rows under its headings");
            }
            Sheet offers = wb.getSheet(OFFERS);
            if (offers != null) {
                for (Map<String, String> r : rows(offers)) {
                    String at = OFFERS + " row " + r.get("#");
                    Offer o = new Offer();
                    o.setCategory(required(r, "category", at));
                    o.setTitle(required(r, "title", at));
                    o.setDescription(r.get("description"));
                    o.setBrand(r.get("brand"));
                    company(byRef, r, at).getOffers().add(o);
                }
            }
            Sheet projects = wb.getSheet(PROJECTS);
            if (projects != null) {
                for (Map<String, String> r : rows(projects)) {
                    String at = PROJECTS + " row " + r.get("#");
                    Project p = new Project();
                    p.setName(required(r, "name", at));
                    p.setBuildingType(
                            value(
                                    Building.BuildingType.class,
                                    r.get("buildingtype"),
                                    at,
                                    "buildingType"));
                    p.setStatus(
                            value(Building.BuildingStatus.class, r.get("status"), at, "status"));
                    p.setTotalFloors(whole(r.get("totalfloors"), at, "totalFloors"));
                    p.setTotalUnits(whole(r.get("totalunits"), at, "totalUnits"));
                    p.setAddress(r.get("address"));
                    p.setCity(r.get("city"));
                    p.setDescription(r.get("description"));
                    p.setAmenities(r.get("amenities"));
                    company(byRef, r, at).getProjects().add(p);
                }
            }
            return file;
        } catch (IOException
                | org.apache.poi.UnsupportedFileFormatException
                | org.apache.poi.EmptyFileException e) {
            throw new BusinessException("The file could not be read as an Excel workbook (.xlsx)");
        }
    }

    private static Company company(Map<String, Company> byRef, Map<String, String> r, String at) {
        String ref = required(r, "company", at);
        Company c = byRef.get(slug(ref));
        if (c == null) c = byRef.get(ref.trim().toLowerCase(Locale.ROOT));
        if (c == null) {
            throw new BusinessException(
                    at
                            + ": company \""
                            + ref
                            + "\" is not on the "
                            + COMPANIES
                            + " sheet (use its key or exact name)");
        }
        return c;
    }

    /**
     * Rows under the heading row, as heading -> text; blank rows are skipped. "#" is the row
     * number.
     */
    private static List<Map<String, String>> rows(Sheet sheet) {
        DataFormatter fmt = new DataFormatter();
        Row head = sheet.getRow(sheet.getFirstRowNum());
        List<Map<String, String>> out = new ArrayList<>();
        if (head == null) return out;
        Map<Integer, String> names = new LinkedHashMap<>();
        for (Cell c : head) {
            String h = fmt.formatCellValue(c).replaceAll("[\\s_*]+", "").toLowerCase(Locale.ROOT);
            if (!h.isEmpty()) names.put(c.getColumnIndex(), h);
        }
        for (int i = sheet.getFirstRowNum() + 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            Map<String, String> r = new HashMap<>();
            for (Map.Entry<Integer, String> n : names.entrySet()) {
                Cell c = row.getCell(n.getKey());
                String v = c == null ? "" : fmt.formatCellValue(c).trim();
                if (!v.isEmpty()) r.put(n.getValue(), v);
            }
            if (r.isEmpty()) continue;
            r.put("#", String.valueOf(i + 1));
            out.add(r);
        }
        return out;
    }

    private static String required(Map<String, String> r, String column, String at) {
        String v = r.get(column);
        if (v == null) throw new BusinessException(at + ": the " + column + " is missing");
        return v;
    }

    private static String code(String v) {
        return v.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s\\-]+", "_");
    }

    private static <E extends Enum<E>> E value(
            Class<E> type, String raw, String at, String column) {
        if (raw == null) return null;
        try {
            return Enum.valueOf(type, code(raw));
        } catch (IllegalArgumentException e) {
            throw bad(at, column, raw, type.getEnumConstants());
        }
    }

    private static BusinessException bad(String at, String column, String raw, Object[] allowed) {
        return new BusinessException(
                at + ": " + column + " \"" + raw + "\" is not one of " + Arrays.toString(allowed));
    }

    private static BigDecimal number(String raw, String at, String column) {
        if (raw == null) return null;
        try {
            return new BigDecimal(raw.replace(",", "").trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(at + ": " + column + " \"" + raw + "\" is not a number");
        }
    }

    private static Integer whole(String raw, String at, String column) {
        BigDecimal n = number(raw, at, column);
        return n == null ? null : n.intValue();
    }

    private static List<String> list(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String part : raw.split("[,;\\n]+")) {
            if (!part.isBlank()) out.add(part.trim());
        }
        return out;
    }

    static String slug(String s) {
        return s.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
    }

    // ---------------------------------------------------------------- writing

    /** The list as a workbook, with an instructions sheet and dropdowns; no category list. */
    static byte[] write(SeedFile file) {
        return write(file, List.of());
    }

    /**
     * The list as a workbook to edit and upload. {@code categories} are the marketplace category
     * slugs an offer may use: they fill the dropdown on the Offers sheet.
     */
    static byte[] write(SeedFile file, List<String> categories) {
        try (Workbook wb = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = wb.createCellStyle();
            Font f = wb.createFont();
            f.setBold(true);
            bold.setFont(f);

            instructions(wb, bold);
            Sheet cs = sheet(wb, COMPANIES, COMPANY_COLUMNS, bold);
            Sheet os = sheet(wb, OFFERS, OFFER_COLUMNS, bold);
            Sheet ps = sheet(wb, PROJECTS, PROJECT_COLUMNS, bold);
            int ci = 1, oi = 1, pi = 1;
            for (Company c : file.getCompanies()) {
                if (!c.isSeed()) continue;
                row(
                        cs,
                        ci++,
                        c.getKey(),
                        c.getName(),
                        name(c.getType()),
                        c.getOrganizationStatus() == null
                                ? "APPROVED"
                                : c.getOrganizationStatus().name(),
                        name(c.getSponsorTier()),
                        c.getReservationStatus(),
                        c.getAmount(),
                        c.getAmountPaid(),
                        String.join(", ", c.getBooths()),
                        c.getEmail(),
                        String.join(", ", c.getPhones()),
                        c.getWebsite(),
                        c.getAddress(),
                        c.getCity(),
                        c.getCountry(),
                        c.getDescription(),
                        c.getFacebookUrl(),
                        c.getInstagramUrl(),
                        c.getLinkedinUrl(),
                        c.getTwitterUrl(),
                        c.getYoutubeUrl());
                for (Offer o : c.getOffers()) {
                    row(
                            os,
                            oi++,
                            c.getKey(),
                            o.getCategory(),
                            o.getTitle(),
                            o.getDescription(),
                            o.getBrand());
                }
                for (Project p : c.getProjects()) {
                    row(
                            ps,
                            pi++,
                            c.getKey(),
                            p.getName(),
                            name(p.getBuildingType()),
                            name(p.getStatus()),
                            p.getTotalFloors(),
                            p.getTotalUnits(),
                            p.getAddress(),
                            p.getCity(),
                            p.getDescription(),
                            p.getAmenities());
                }
            }
            dropdown(
                    cs,
                    COMPANY_COLUMNS.indexOf("type"),
                    names(Organization.OrganizationType.values()));
            dropdown(
                    cs,
                    COMPANY_COLUMNS.indexOf("status"),
                    names(Organization.OrganizationStatus.values()));
            dropdown(
                    cs,
                    COMPANY_COLUMNS.indexOf("sponsorTier"),
                    names(Sponsorship.SponsorshipType.values()));
            dropdown(cs, COMPANY_COLUMNS.indexOf("reservationStatus"), RESERVATION_STATUSES);
            dropdown(
                    ps,
                    PROJECT_COLUMNS.indexOf("buildingType"),
                    names(Building.BuildingType.values()));
            dropdown(
                    ps, PROJECT_COLUMNS.indexOf("status"), names(Building.BuildingStatus.values()));
            if (!categories.isEmpty()) {
                // Too many for an inline list: they live on their own sheet and the dropdown points
                // there.
                Sheet lists = wb.createSheet(LISTS);
                lists.createRow(0).createCell(0).setCellValue("Offer categories");
                lists.getRow(0).getCell(0).setCellStyle(bold);
                for (int i = 0; i < categories.size(); i++) {
                    lists.createRow(i + 1).createCell(0).setCellValue(categories.get(i));
                }
                lists.setColumnWidth(0, 40 * 256);
                DataValidationHelper h = os.getDataValidationHelper();
                DataValidation v =
                        h.createValidation(
                                h.createFormulaListConstraint(
                                        LISTS + "!$A$2:$A$" + (categories.size() + 1)),
                                new CellRangeAddressList(
                                        1,
                                        LAST_ROW,
                                        OFFER_COLUMNS.indexOf("category"),
                                        OFFER_COLUMNS.indexOf("category")));
                v.setShowErrorBox(true);
                os.addValidationData(v);
            }
            wb.setActiveSheet(wb.getSheetIndex(COMPANIES));
            wb.setSelectedTab(wb.getSheetIndex(COMPANIES));
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not write the workbook", e);
        }
    }

    private static String[] names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toArray(String[]::new);
    }

    /** A pick-list on every data row of a column; a value typed by hand is still accepted. */
    private static void dropdown(Sheet s, int column, String[] values) {
        DataValidationHelper h = s.getDataValidationHelper();
        DataValidation v =
                h.createValidation(
                        h.createExplicitListConstraint(values),
                        new CellRangeAddressList(1, LAST_ROW, column, column));
        v.setShowErrorBox(true);
        s.addValidationData(v);
    }

    private static void instructions(Workbook wb, CellStyle bold) {
        Sheet s = wb.createSheet(INSTRUCTIONS);
        s.setColumnWidth(0, 26 * 256);
        s.setColumnWidth(1, 14 * 256);
        s.setColumnWidth(2, 110 * 256);
        String[][] lines = {
            {"How to use this workbook", "", ""},
            {
                "",
                "",
                "Fill in the Companies sheet, one row per company. Offers and Projects are optional sheets; each of their rows names its company by key or exact name."
            },
            {
                "",
                "",
                "Keep the heading row. The rows already there are the current list: edit them, add rows under them, or delete the ones you do not want loaded."
            },
            {
                "",
                "",
                "Upload the file on the Seed data page. If any row is wrong nothing is loaded and the message names the sheet and row."
            },
            {
                "",
                "",
                "Loading is safe to repeat. A company already on the platform is recognised by its key, its email or website, or a similar name (spelling mistakes are allowed for) and is updated: a filled-in cell replaces the stored value, an empty cell changes nothing, and its name is kept. No email is sent."
            },
            {"", "", ""},
            {"Companies", "", ""},
            {
                "key",
                "optional",
                "Stable identifier, lower-case with dashes (merit-properties). Left empty, it is made from the name. Never change it once loaded."
            },
            {"name", "required", "The company's registered name."},
            {
                "type",
                "required",
                "Pick from the list: "
                        + String.join(", ", names(Organization.OrganizationType.values()))
                        + "."
            },
            {
                "status",
                "optional",
                "APPROVED (public) when empty. PENDING_APPROVAL keeps the company unpublished while it holds its booth."
            },
            {
                "sponsorTier",
                "optional",
                "The package the company confirmed: "
                        + String.join(", ", names(Sponsorship.SponsorshipType.values()))
                        + ". Without it no reservation or application is created."
            },
            {
                "reservationStatus",
                "optional",
                "SIGNED when empty. One of " + String.join(", ", RESERVATION_STATUSES) + "."
            },
            {
                "amount",
                "optional",
                "What the company agreed to pay, in ETB. Empty: the price of the tier's package is used."
            },
            {
                "amountPaid",
                "optional",
                "What has been paid so far, in ETB. Ignored when reservationStatus is PAID (the full amount counts as paid)."
            },
            {
                "booths",
                "optional",
                "Booth codes from the floor plan, separated by commas: C101, C102. A booth someone else holds is reported so it can be released. On a repeat load, a booth the company held that is no longer listed here is released; an empty cell changes nothing."
            },
            {
                "email",
                "optional",
                "Contact email. Without it the reservation has no contact email."
            },
            {"phones", "optional", "Written as +251…, separated by commas when there are several."},
            {"website … youtubeUrl", "optional", "Full addresses starting with https://."},
            {"address, city, country", "optional", "Country is Ethiopia when empty."},
            {"description", "optional", "Shown on the company's public profile."},
            {"", "", ""},
            {
                "Offers",
                "",
                "A product line or service; loaded as a marketplace listing with the price on request."
            },
            {"company", "required", "The company's key or exact name from the Companies sheet."},
            {
                "category",
                "required",
                "Pick from the list (the "
                        + LISTS
                        + " sheet holds the marketplace categories). The category must be open to the company's type."
            },
            {"title", "required", "Name of the product line or service."},
            {"description, brand", "optional", ""},
            {"", "", ""},
            {"Projects", "", "A development of a real estate company; loaded as a building."},
            {"company", "required", "The company's key or exact name from the Companies sheet."},
            {"name", "required", "Name of the project."},
            {
                "buildingType",
                "needed",
                "Pick from the list. A project is loaded as a building only when buildingType, status, totalFloors and totalUnits are all filled in."
            },
            {"status", "needed", "Construction status; pick from the list."},
            {"totalFloors, totalUnits", "needed", "Whole numbers."},
            {
                "address, city, description, amenities",
                "optional",
                "City is Addis Ababa when empty."
            },
        };
        for (int i = 0; i < lines.length; i++) {
            Row r = s.createRow(i);
            for (int c = 0; c < 3; c++) r.createCell(c).setCellValue(lines[i][c]);
            if (lines[i][1].isEmpty() && !lines[i][0].isEmpty()) r.getCell(0).setCellStyle(bold);
        }
    }

    private static String name(Enum<?> e) {
        return e == null ? null : e.name();
    }

    private static Sheet sheet(Workbook wb, String name, List<String> columns, CellStyle bold) {
        Sheet s = wb.createSheet(name);
        Row head = s.createRow(0);
        for (int i = 0; i < columns.size(); i++) {
            Cell c = head.createCell(i);
            c.setCellValue(columns.get(i));
            c.setCellStyle(bold);
            s.setColumnWidth(i, 22 * 256);
        }
        s.createFreezePane(0, 1);
        return s;
    }

    private static void row(Sheet s, int index, Object... values) {
        Row r = s.createRow(index);
        for (int i = 0; i < values.length; i++) {
            Object v = values[i];
            if (v == null) continue;
            if (v instanceof Number n) r.createCell(i).setCellValue(n.doubleValue());
            else r.createCell(i).setCellValue(v.toString());
        }
    }
}
