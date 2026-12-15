package com.housingplatform.admin.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Company;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.SeedFile;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.shared.exception.BusinessException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** The Excel layout carries everything the JSON list does, and reports mistakes by row. */
class ConfirmedSponsorExcelTest {

    private SeedFile json() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/seed/confirmed-sponsors.json")) {
            return new ObjectMapper().readValue(in, SeedFile.class);
        }
    }

    @Test
    void theTemplateRoundTripsTheWholeList() throws Exception {
        SeedFile original = json();
        SeedFile back =
                ConfirmedSponsorExcel.read(
                        new ByteArrayInputStream(ConfirmedSponsorExcel.write(original)));

        assertThat(back.getCompanies()).hasSameSizeAs(original.getCompanies());
        for (int i = 0; i < original.getCompanies().size(); i++) {
            Company a = original.getCompanies().get(i);
            Company b = back.getCompanies().get(i);
            assertThat(b.getKey()).isEqualTo(a.getKey());
            assertThat(b.getName()).isEqualTo(a.getName());
            assertThat(b.getType()).isEqualTo(a.getType());
            assertThat(b.getSponsorTier()).isEqualTo(a.getSponsorTier());
            assertThat(b.getBooths()).isEqualTo(a.getBooths());
            assertThat(b.getPhones()).isEqualTo(a.getPhones());
            assertThat(b.getEmail()).isEqualTo(a.getEmail());
            assertThat(b.getDescription()).isEqualTo(a.getDescription());
            // A workbook carries the text of an offer; its pictures stay with the built-in list.
            assertThat(b.getOffers())
                    .usingRecursiveComparison()
                    .ignoringFields("images")
                    .isEqualTo(a.getOffers());
            // Likewise a project's text; the pictures of its building stay with the built-in list.
            assertThat(b.getProjects())
                    .usingRecursiveComparison()
                    .ignoringFields("images")
                    .isEqualTo(a.getProjects());
            // An absent status means approved, and the template writes that out.
            assertThat(b.getOrganizationStatus())
                    .isEqualTo(
                            a.getOrganizationStatus() == null
                                    ? Organization.OrganizationStatus.APPROVED
                                    : a.getOrganizationStatus());
        }
    }

    @Test
    void theTemplateCarriesInstructionsAndDropdownsAndStillReadsBack() throws Exception {
        byte[] xlsx =
                ConfirmedSponsorExcel.write(
                        json(), java.util.List.of("materials-cement", "services-design"));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertThat(wb.getSheetAt(0).getSheetName()).isEqualTo("Instructions");
            assertThat(wb.getSheet("Instructions").getRow(0).getCell(0).getStringCellValue())
                    .contains("How to use");
            // type, status, sponsorTier, reservationStatus
            assertThat(wb.getSheet("Companies").getDataValidations()).hasSize(4);
            assertThat(wb.getSheet("Projects").getDataValidations()).hasSize(2);
            assertThat(wb.getSheet("Offers").getDataValidations()).hasSize(1);
            assertThat(wb.getSheet("Lists").getRow(1).getCell(0).getStringCellValue())
                    .isEqualTo("materials-cement");
            // The workbook opens on the sheet to fill in.
            assertThat(wb.getActiveSheetIndex()).isEqualTo(wb.getSheetIndex("Companies"));
        }
        assertThat(ConfirmedSponsorExcel.read(new ByteArrayInputStream(xlsx)).getCompanies())
                .hasSameSizeAs(json().getCompanies());
    }

    private byte[] workbook(String[] head, String[]... rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("Companies");
            Row h = s.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            for (int r = 0; r < rows.length; r++) {
                Row row = s.createRow(r + 1);
                for (int i = 0; i < rows[r].length; i++) row.createCell(i).setCellValue(rows[r][i]);
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void readsFriendlyHeadingsAndDerivesTheKeyFromTheName() throws Exception {
        byte[] xlsx =
                workbook(
                        new String[] {"Name", "Type", "Sponsor Tier", "Booths", "Phones", "Status"},
                        new String[] {
                            "Abay Cement PLC",
                            "supplier",
                            "gold",
                            "A106; A108",
                            "+251911000000",
                            "approved"
                        });
        Company c =
                ConfirmedSponsorExcel.read(new ByteArrayInputStream(xlsx)).getCompanies().get(0);
        assertThat(c.getKey()).isEqualTo("abay-cement-plc");
        assertThat(c.getType()).isEqualTo(Organization.OrganizationType.SUPPLIER);
        assertThat(c.getSponsorTier()).isEqualTo(Sponsorship.SponsorshipType.GOLD);
        assertThat(c.getBooths()).containsExactly("A106", "A108");
        assertThat(c.getOrganizationStatus()).isEqualTo(Organization.OrganizationStatus.APPROVED);
    }

    @Test
    void namesTheSheetAndRowOfAMistake() throws Exception {
        byte[] noType =
                workbook(new String[] {"name", "type"}, new String[] {"Abay Cement PLC", ""});
        assertThatThrownBy(() -> ConfirmedSponsorExcel.read(new ByteArrayInputStream(noType)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Companies row 2")
                .hasMessageContaining("type");
        byte[] badTier =
                workbook(
                        new String[] {"name", "type", "sponsorTier"},
                        new String[] {"Abay", "SUPPLIER", "Diamond"});
        assertThatThrownBy(() -> ConfirmedSponsorExcel.read(new ByteArrayInputStream(badTier)))
                .hasMessageContaining("Diamond")
                .hasMessageContaining("GOLD");
        assertThatThrownBy(
                        () ->
                                ConfirmedSponsorExcel.read(
                                        new ByteArrayInputStream("not excel".getBytes())))
                .isInstanceOf(BusinessException.class);
    }
}
