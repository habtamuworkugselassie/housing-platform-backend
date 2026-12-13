package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.Report;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.SeedFile;
import com.housingplatform.admin.dto.ConfirmedSponsorSeedDtos.SeedStatus;

/**
 * Loads the confirmed sponsors of the expo from {@code seed/confirmed-sponsors.json}: each
 * company's directory entry, the projects or products it really offers, its reservation for the
 * package it confirmed and the booths the organizer allocated to it.
 *
 * <p>The data is real, researched from the companies' own websites, so nothing here carries the
 * {@code sample} flag and nothing is invented to fill a gap: a field the research could not confirm
 * is absent from the file and stays empty.
 *
 * <p>Safe to run again. A company already on the platform is recognised by its seed key, by the
 * same email or website, or by a name that is the same once case, punctuation, the legal form and a
 * typing mistake are allowed for ({@link com.housingplatform.shared.util.CompanyNames}); it is then
 * brought up to date from the list (a value on the list replaces the stored one, an empty one
 * changes nothing, the name is kept) and what is missing is added. Two equally likely matches are
 * never guessed between. No email is sent to anyone: reservations are created without a
 * confirmation and with their reminders switched off, because these companies agreed their package
 * with the organizer directly.
 *
 * <p>Booths are an organizer allocation. They are assigned as the file says even where that is more
 * booths, or a better row, than the package gives a company that reserves online; the report lists
 * each such exception so it is a decision on record rather than a surprise.
 */
public interface ConfirmedSponsorSeedService {

    /** Reads {@code seed/confirmed-sponsors.json} from the classpath. */
    SeedFile read();

    /** Loads the file on the classpath. */
    Report apply();

    /** Loads the given companies; what is already there is left as it is. */
    Report apply(SeedFile file);

    /**
     * Loads the given companies. With {@code approve}, every organization on the list that is still
     * waiting for approval is approved, so it is public; a rejected or suspended one is left alone.
     */
    Report apply(SeedFile file, boolean approve);

    /** Loads the file on the classpath, approving as {@link #apply(SeedFile, boolean)} does. */
    Report apply(boolean approve);

    /**
     * Reads an Excel workbook (.xlsx) in the layout of {@link #template()}: a "Companies" sheet and
     * optional "Offers" and "Projects" sheets. A mistake is reported with its sheet and row.
     */
    SeedFile readExcel(java.io.InputStream in);

    /** The current list as an Excel workbook: the template to fill in and upload. */
    byte[] template();

    /** Which companies of the file are already loaded; changes nothing. */
    SeedStatus status();
}
