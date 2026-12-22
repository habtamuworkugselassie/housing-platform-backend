package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.TenderBoardFilters;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.repository.*;
import com.housingplatform.property.dto.DocumentFile;
import com.housingplatform.shared.security.UserContext;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.web.multipart.MultipartFile;

/**
 * Tenders: the developer console (draft, publish, invite, questions, opening, scoring, award), the
 * public board and the sealed-bid rule. Bids themselves live in {@link TenderBidService}.
 */
public interface TenderService {

    Page<TenderResponse> board(TenderBoardFilters f, int page, int size);

    TenderResponse publicDetail(String reference);

    /** Whether a tender with this reference is visible to everyone (published, public). */
    boolean existsPublic(String reference);

    /**
     * The public tender for crawlers: same visibility rule as {@link #publicDetail}, not counted as
     * a view.
     */
    TenderResponse seoDetail(String reference);

    TenderSummary summary();

    DocumentFile document(UUID tenderId, UUID docId);

    /** Public tenders are visible to all; invited ones to the developer, invitees and admins. */
    boolean canSee(Tender t);

    Organization developerOrganization();

    List<TenderResponse> mine();

    TenderResponse mineOne(UUID id);

    TenderResponse create(TenderRequest r);

    TenderResponse update(UUID id, TenderRequest r);

    TenderResponse publish(UUID id);

    TenderResponse cancel(UUID id, String reason);

    /**
     * Closes submissions now (before the deadline) and opens the bids at once if opening is due.
     */
    TenderResponse close(UUID id);

    /** Takes bids again until a new deadline; refused once bids were opened and read. */
    TenderResponse reopen(
            UUID id, java.time.LocalDateTime submissionDeadline, java.time.LocalDateTime openingAt);

    TenderResponse invite(UUID id, List<UUID> organizationIds);

    List<InvitationResponse> invitationsOf(UUID id);

    TenderResponse answer(UUID id, UUID questionId, String answer, boolean publish);

    TenderResponse addDocuments(UUID id, List<MultipartFile> files, List<String> captions);

    TenderResponse removeDocument(UUID id, UUID docId);

    /** Bids as the developer sees them: sealed (count and bidder names only) until opening. */
    List<BidResponse> bidsOf(UUID id);

    BidResponse score(UUID id, UUID bidId, ScoreRequest r);

    BidResponse shortlist(UUID id, UUID bidId, boolean shortlisted);

    BidResponse rejectBid(UUID id, UUID bidId, String reason);

    TenderResponse award(UUID id, AwardRequest r);

    /** Price score: lowest live bid gets 100, others proportionally; total = weighted sum. */
    void rescore(Tender t);

    Page<TenderResponse> adminList(Tender.Status status, String q, int page, int size);

    void closeSubmissions(Tender t);

    /**
     * Invites the companies that have come to fit an open tender since it was published (approved,
     * verified or registered later); returns how many. Those already invited are left alone.
     */
    int inviteNewlyEligible(UUID tenderId);

    void openBids(Tender t);

    Tender load(UUID id);

    Tender loadOwn(UUID id);

    TenderResponse toResponse(Tender t, boolean full);

    Eligibility eligibilityFor(Tender t);

    BidResponse toBid(TenderBid b, boolean unsealed);

    static void record(Tender t, Tender.Status s, String note) {
        t.getHistory()
                .add(
                        TenderHistory.builder()
                                .tender(t)
                                .status(s)
                                .note(MarketQuoteService.trim(note, 1000))
                                .actorUserId(UserContext.getCurrentUserIdOrNull())
                                .build());
    }
}
