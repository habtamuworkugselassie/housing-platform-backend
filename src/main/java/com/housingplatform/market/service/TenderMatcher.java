package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBidderPrefs;
import com.housingplatform.market.domain.TenderInvitation;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.repository.TenderBidderPrefsRepository;
import com.housingplatform.market.repository.TenderInvitationRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who gets invited when a tender is published: APPROVED organizations of an eligible type, at or
 * above the minimum verification level, that list in the tender's category (or opted in to it) and
 * have not switched auto-invitations off.
 */
@Component
@RequiredArgsConstructor
public class TenderMatcher {

    private final OrganizationRepository organizations;
    private final MarketListingRepository listings;
    private final TenderBidderPrefsRepository prefs;
    private final TenderInvitationRepository invitations;
    private final MarketNotifier notifier;

    @Transactional
    public int inviteEligible(Tender t) {
        int n = 0;
        for (Organization org :
                organizations.findByStatus(Organization.OrganizationStatus.APPROVED)) {
            if (!matches(t, org)) continue;
            if (invite(t, org, TenderInvitation.Source.AUTO_MATCH, true)) n++;
        }
        return n;
    }

    public boolean matches(Tender t, Organization org) {
        if (org.getId().equals(t.getDeveloper().getId())) return false;
        if (!t.eligibleTypes().contains(org.getType())) return false;
        Organization.VerificationLevel level =
                org.getVerificationLevel() == null
                        ? Organization.VerificationLevel.NONE
                        : org.getVerificationLevel();
        if (level == Organization.VerificationLevel.NONE
                || level.ordinal() < t.getMinVerification().ordinal()) return false;
        TenderBidderPrefs p = prefs.findById(org.getId()).orElse(null);
        if (p != null && !p.isAutoInvite()) return false;
        UUID cat = t.getCategory().getId();
        UUID group =
                t.getCategory().getParent() != null ? t.getCategory().getParent().getId() : null;
        boolean listsHere =
                listings
                        .findByOrganizationIdAndStatusOrderByPublishedAtDesc(
                                org.getId(), MarketListing.Status.PUBLISHED)
                        .stream()
                        .anyMatch(
                                l ->
                                        l.getCategory().getId().equals(cat)
                                                || (group != null
                                                        && l.getCategory().getParent() != null
                                                        && l.getCategory()
                                                                .getParent()
                                                                .getId()
                                                                .equals(group)));
        boolean optedIn =
                p != null
                        && (p.categories().contains(cat)
                                || (group != null && p.categories().contains(group)));
        return listsHere || optedIn;
    }

    /**
     * Creates the invitation if missing; notifies when the tender is open. Returns true when new.
     */
    @Transactional
    public boolean invite(
            Tender t, Organization org, TenderInvitation.Source source, boolean notify) {
        if (invitations.findByTenderIdAndOrganizationId(t.getId(), org.getId()).isPresent())
            return false;
        TenderInvitation i =
                TenderInvitation.builder()
                        .tender(t)
                        .organization(org)
                        .source(source)
                        .notifiedAt(notify ? LocalDateTime.now() : null)
                        .build();
        invitations.save(i);
        if (notify) notifier.tenderInvitation(t, org);
        return true;
    }

    /** Invitations created while in draft get their notification at publish time. */
    @Transactional
    public void notifyPending(Tender t) {
        List<TenderInvitation> all = invitations.findByTenderIdOrderByCreatedAtAsc(t.getId());
        for (TenderInvitation i : all) {
            if (i.getNotifiedAt() == null) {
                i.setNotifiedAt(LocalDateTime.now());
                notifier.tenderInvitation(t, i.getOrganization());
            }
        }
    }
}
