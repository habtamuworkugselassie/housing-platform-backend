package com.housingplatform.identity.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.dto.EtradeDocumentsResponse;
import com.housingplatform.identity.dto.TinChangeResponse;
import com.housingplatform.identity.dto.TinStatusResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;

/**
 * Changing the TIN of a company whose TIN is relied on: a request that keeps the active TIN, asks
 * eTrade again and waits for an admin. eTrade helps the reviewer; it does not prove who owns the
 * company or that its taxes are paid.
 */
public interface OrganizationTinChangeService {

    /** A TIN that others rely on is not typed over: approved, or showing a verification badge. */
    boolean isLocked(Organization organization);

    TinStatusResponse status(UUID organizationId);

    /**
     * Writes the TIN of a company whose TIN is not relied on yet (ten digits). A locked one is
     * refused: it changes with {@link #request}.
     */
    TinStatusResponse setTin(UUID organizationId, String tin);

    TinChangeResponse request(UUID organizationId, String tin, String reason);

    TinChangeResponse cancel(UUID organizationId, UUID changeId);

    Page<TinChangeResponse> adminList(Map<String, String> params);

    TinChangeResponse adminGet(UUID changeId);

    long countWaiting();

    /** Asks eTrade again and replaces the snapshot of a waiting request. */
    TinChangeResponse recheck(UUID changeId);

    TinChangeResponse approve(UUID changeId, String note);

    TinChangeResponse reject(UUID changeId, String note);

    /**
     * Writes the company's eTrade record as its business registration and licence documents, where
     * it has none, waiting for an admin's review. The TIN certificate and the VAT certificate are
     * the tax authority's and are not on eTrade.
     */
    EtradeDocumentsResponse documentsFromEtrade(UUID organizationId);
}
