package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.EtradeBusinessDetails;

/**
 * The record eTrade holds for a TIN, written out as a page a reviewer can open: the company's
 * registration and every licence under the TIN, with the day it was read and where to see it.
 */
public interface EtradeRecordPdf {

    /** {@code licences} false leaves the licence list out (the registration extract). */
    byte[] write(EtradeBusinessDetails record, boolean licences);
}
