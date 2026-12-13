package com.housingplatform.shared.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CompanyNamesTest {

    @Test
    void theSameCompanyInDifferentSpellings() {
        assertThat(CompanyNames.same("Merit Properties PLC", "merit properties")).isTrue();
        assertThat(CompanyNames.same("Merit Properties PLC", "MERIT PROPERTIES P.L.C.")).isTrue();
        assertThat(CompanyNames.same("Merit Properties PLC", "Merit Propertis PLC"))
                .isTrue(); // typo
        assertThat(CompanyNames.same("Merit Properties PLC", "Merit Porperties"))
                .isTrue(); // swapped letters
        assertThat(
                        CompanyNames.same(
                                "Merit Properties PLC", "Properties Merit Private Limited Company"))
                .isTrue();
        assertThat(
                        CompanyNames.same(
                                "Gemshu Beyene Construction PLC", "Gemshu-Beyene Construction"))
                .isTrue();
        assertThat(CompanyNames.same("Hast Enterprise", "Hast  Enterprise Pvt. Ltd. Co.")).isTrue();
        assertThat(
                        CompanyNames.same(
                                "Power Blue Nile Cable and Wire Manufacturing PLC",
                                "Power Blue Nile Cable & Wire Manufacturing"))
                .isTrue();
        assertThat(CompanyNames.same("ድሪም ቲም ትሬዲንግ ኃ.የተ.የግ.ማ", "ድሪም ቲም ትሬዲንግ")).isTrue();
    }

    @Test
    void differentCompaniesStayDifferent() {
        assertThat(CompanyNames.same("Wise PLC", "Wise Building Solution")).isFalse();
        assertThat(CompanyNames.same("Abay Bank", "Awash Bank")).isFalse();
        assertThat(CompanyNames.same("Ayat Real Estate", "Ovid Real Estate")).isFalse();
        assertThat(CompanyNames.same("Midroc Construction", "Midroc Investment Group")).isFalse();
        assertThat(CompanyNames.same("Compass Properties", "Merit Properties")).isFalse();
        assertThat(CompanyNames.same("Abay", "Aba")).isFalse(); // too short to forgive a letter
        assertThat(CompanyNames.same("", "PLC")).isFalse();
    }
}
