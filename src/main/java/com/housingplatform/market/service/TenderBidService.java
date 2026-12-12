package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.repository.*;
import java.util.*;

/**
 * Bidder console: invitations, drafts, submission with versioning, withdrawal, questions, prefs.
 */
public interface TenderBidService {

    Organization bidderOrganization();

    /** Tenders the organization was invited to, plus any it has a bid on. */
    List<TenderResponse> invited();

    List<BidResponse> myBids();

    TenderResponse decline(UUID tenderId);

    BidResponse draft(UUID tenderId);

    BidResponse saveDraft(UUID tenderId, BidRequest r);

    /** Submits the current draft; a resubmission keeps the previous version. */
    BidResponse submit(UUID tenderId, BidRequest r);

    BidResponse withdraw(UUID tenderId);

    TenderResponse ask(UUID tenderId, String question);

    PrefsResponse prefs();

    PrefsResponse savePrefs(PrefsRequest r);
}
