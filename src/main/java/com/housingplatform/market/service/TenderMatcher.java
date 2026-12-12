package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderInvitation;

/**
 * Who gets invited when a tender is published: APPROVED organizations of an eligible type, at or
 * above the minimum verification level, that list in the tender's category (or opted in to it) and
 * have not switched auto-invitations off.
 */
public interface TenderMatcher {

    int inviteEligible(Tender t);

    boolean matches(Tender t, Organization org);

    /**
     * Creates the invitation if missing; notifies when the tender is open. Returns true when new.
     */
    boolean invite(Tender t, Organization org, TenderInvitation.Source source, boolean notify);

    /** Invitations created while in draft get their notification at publish time. */
    void notifyPending(Tender t);
}
