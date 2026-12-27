package com.housingplatform.market.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.TenderBoardFilters;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.repository.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.MarketNotifier;
import com.housingplatform.market.service.MarketQuoteService;
import com.housingplatform.market.service.TenderMatcher;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.dto.DocumentFile;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** See {@link TenderService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class TenderServiceImpl implements TenderService {

    static final Set<Organization.OrganizationType> DEVELOPER_TYPES =
            EnumSet.of(
                    Organization.OrganizationType.REAL_ESTATE_COMPANY,
                    Organization.OrganizationType.DEVELOPER);

    private static final long MAX_DOC_BYTES = 50L * 1024 * 1024;
    private static final int MAX_DOCS = 20;

    private final TenderRepository tenders;
    private final TenderBidRepository bids;
    private final TenderInvitationRepository invitations;
    private final TenderQuestionRepository questions;
    private final OrganizationRepository organizations;
    private final MarketCategoryService categories;
    private final MarketListingService listingService;
    private final MediaStorageService storage;
    private final TenderMatcher matcher;
    private final MarketNotifier notifier;

    /** Optional so the service still builds in unit tests that do not exercise the ledger. */
    private com.housingplatform.market.service.TenderLedgerBook ledgerBook;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLedgerBook(com.housingplatform.market.service.TenderLedgerBook ledgerBook) {
        this.ledgerBook = ledgerBook;
    }

    // ------------------------------------------------------------------ public board

    @Override
    @Transactional(readOnly = true)
    public Page<TenderResponse> board(TenderBoardFilters f, int page, int size) {
        Specification<Tender> spec =
                (root, cq, cb) ->
                        cb.and(
                                cb.equal(root.get("visibility"), Tender.Visibility.PUBLIC),
                                cb.notEqual(root.get("status"), Tender.Status.DRAFT),
                                cb.notEqual(root.get("status"), Tender.Status.CANCELLED));
        if (f.status() != null)
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), f.status()));
        if (f.developerId() != null)
            spec =
                    spec.and(
                            (root, cq, cb) ->
                                    cb.equal(root.get("developer").get("id"), f.developerId()));
        if (f.category() != null && !f.category().isBlank()) {
            MarketCategory c = categories.loadBySlug(f.category().trim());
            spec =
                    spec.and(
                            (root, cq, cb) ->
                                    c.getParent() == null
                                            ? cb.equal(
                                                    root.get("category").get("parent").get("id"),
                                                    c.getId())
                                            : cb.equal(root.get("category").get("id"), c.getId()));
        }
        if (f.region() != null && !f.region().isBlank())
            spec =
                    spec.and(
                            (root, cq, cb) ->
                                    cb.like(
                                            cb.lower(root.get("region")),
                                            "%" + f.region().trim().toLowerCase() + "%"));
        if (f.q() != null && !f.q().isBlank()) {
            String like = "%" + f.q().trim().toLowerCase() + "%";
            spec =
                    spec.and(
                            (root, cq, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("title")), like),
                                            cb.like(cb.lower(root.get("reference")), like),
                                            cb.like(
                                                    cb.lower(root.get("developer").get("name")),
                                                    like)));
        }
        Sort sort =
                Sort.by(Sort.Order.asc("status"), Sort.Order.asc("submissionDeadline").nullsLast());
        return tenders.findAll(
                        spec,
                        PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 60), sort))
                .map(t -> toResponse(t, false));
    }

    @Override
    @Transactional
    public TenderResponse publicDetail(String reference) {
        Tender t =
                tenders.findByReference(reference)
                        .orElseThrow(() -> new ResourceNotFoundException("Tender " + reference));
        if (!canSee(t)) throw new ResourceNotFoundException("Tender " + reference);
        tenders.incrementViews(t.getId());
        UserContext.getCurrentUserOrganizationId()
                .flatMap(o -> invitations.findByTenderIdAndOrganizationId(t.getId(), o))
                .ifPresent(
                        i -> {
                            if (i.getViewedAt() == null) i.setViewedAt(LocalDateTime.now());
                        });
        return toResponse(t, true);
    }

    /** Whether a tender with this reference is visible to everyone (published, public). */
    @Override
    @Transactional(readOnly = true)
    public boolean existsPublic(String reference) {
        return tenders.findByReference(reference).map(this::canSee).orElse(false);
    }

    /**
     * The public tender for crawlers: same visibility rule as {@link #publicDetail}, not counted as
     * a view.
     */
    @Override
    @Transactional(readOnly = true)
    public TenderResponse seoDetail(String reference) {
        Tender t =
                tenders.findByReference(reference)
                        .orElseThrow(() -> new ResourceNotFoundException("Tender " + reference));
        if (!canSee(t)) throw new ResourceNotFoundException("Tender " + reference);
        return toResponse(t, false);
    }

    @Override
    @Transactional(readOnly = true)
    public TenderSummary summary() {
        long open =
                tenders.countByStatusAndVisibility(Tender.Status.OPEN, Tender.Visibility.PUBLIC);
        long awarded =
                tenders.countByStatusAndVisibility(Tender.Status.AWARDED, Tender.Visibility.PUBLIC);
        long devs =
                tenders.findAll().stream()
                        .filter(Tender::isListed)
                        .map(t -> t.getDeveloper().getId())
                        .distinct()
                        .count();
        return TenderSummary.builder().open(open).awarded(awarded).developers(devs).build();
    }

    @Override
    @Transactional(readOnly = true)
    public DocumentFile document(UUID tenderId, UUID docId) {
        Tender t = load(tenderId);
        if (!canSee(t)) throw new ResourceNotFoundException("Tender", tenderId);
        MediaAttachment d =
                t.getDocuments().stream()
                        .filter(x -> x.getId().equals(docId))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Document", docId));
        try {
            Path p = storage.resolveUploadPath(d.getImageUrl());
            return new DocumentFile(
                    p,
                    d.getFileName() != null ? d.getFileName() : "document",
                    d.getContentType() != null ? d.getContentType() : "application/octet-stream",
                    Files.size(p));
        } catch (IOException e) {
            throw new ResourceNotFoundException("Document", docId);
        }
    }

    /** Public tenders are visible to all; invited ones to the developer, invitees and admins. */
    @Override
    public boolean canSee(Tender t) {
        if (isOwner(t) || UserContext.isAdmin()) return true;
        if (t.getStatus() == Tender.Status.DRAFT || t.getStatus() == Tender.Status.CANCELLED)
            return false;
        if (t.getVisibility() == Tender.Visibility.PUBLIC) return true;
        return UserContext.getCurrentUserOrganizationId()
                .map(o -> invitations.findByTenderIdAndOrganizationId(t.getId(), o).isPresent())
                .orElse(false);
    }

    // ------------------------------------------------------------------ developer console

    @Override
    @Transactional(readOnly = true)
    public Organization developerOrganization() {
        UUID orgId =
                UserContext.getCurrentUserOrganizationId()
                        .orElseThrow(
                                () ->
                                        new ForbiddenOperationException(
                                                "Your account is not linked to an organization"));
        Organization org =
                organizations
                        .findById(orgId)
                        .orElseThrow(() -> new ResourceNotFoundException("Organization", orgId));
        if (!DEVELOPER_TYPES.contains(org.getType()))
            throw new ForbiddenOperationException("Only real-estate developers can post tenders");
        if (org.getStatus() != Organization.OrganizationStatus.APPROVED)
            throw new ForbiddenOperationException(
                    "The organization must be approved before posting tenders");
        return org;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenderResponse> mine() {
        Organization org = developerOrganization();
        return tenders.findByDeveloperIdOrderByUpdatedAtDesc(org.getId()).stream()
                .map(t -> toResponse(t, false))
                .toList();
    }

    @Override
    @Transactional
    public TenderResponse mineOne(UUID id) {
        return toResponse(loadOwn(id), true);
    }

    @Override
    @Transactional
    public TenderResponse create(TenderRequest r) {
        Organization org = developerOrganization();
        if (org.getVerificationLevel() == Organization.VerificationLevel.NONE)
            throw new ForbiddenOperationException(
                    "Upload your company documents for verification before posting a tender");
        Tender t =
                Tender.builder()
                        .reference(newReference())
                        .developer(org)
                        .createdByUserId(UserContext.getCurrentUserIdOrNull())
                        .build();
        apply(t, r);
        TenderService.record(t, Tender.Status.DRAFT, null);
        t = tenders.save(t);
        if (r.isPublish()) return publish(t.getId());
        return toResponse(t, true);
    }

    @Override
    @Transactional
    public TenderResponse update(UUID id, TenderRequest r) {
        Tender t = loadOwn(id);
        if (t.getStatus() != Tender.Status.DRAFT && t.getStatus() != Tender.Status.OPEN)
            throw new BusinessException("The tender can no longer be edited");
        if (t.getStatus() == Tender.Status.OPEN) {
            // An open tender may only extend its dates and clarify the scope; eligibility stays.
            if (r.getSubmissionDeadline() != null
                    && t.getSubmissionDeadline() != null
                    && r.getSubmissionDeadline().isBefore(t.getSubmissionDeadline()))
                throw new BusinessException(
                        "The submission deadline of an open tender can only be extended");
            if (r.getOpeningAt() != null
                    && t.getOpeningAt() != null
                    && r.getOpeningAt().isBefore(t.getOpeningAt()))
                throw new BusinessException("The opening time can only be moved later");
            t.setTitle(r.getTitle());
            t.setScopeEn(r.getScopeEn());
            t.setScopeAm(r.getScopeAm());
            t.setSiteLocation(r.getSiteLocation());
            if (r.getQuestionsDeadline() != null) t.setQuestionsDeadline(r.getQuestionsDeadline());
            if (r.getSubmissionDeadline() != null)
                t.setSubmissionDeadline(r.getSubmissionDeadline());
            if (r.getOpeningAt() != null) t.setOpeningAt(r.getOpeningAt());
            if (r.getExpectedAwardAt() != null) t.setExpectedAwardAt(r.getExpectedAwardAt());
            validateDates(t);
        } else {
            apply(t, r);
        }
        t = tenders.save(t);
        if (r.isPublish() && t.getStatus() == Tender.Status.DRAFT) return publish(t.getId());
        return toResponse(t, true);
    }

    @Override
    @Transactional
    public TenderResponse publish(UUID id) {
        Tender t = loadOwn(id);
        if (t.getStatus() != Tender.Status.DRAFT)
            throw new BusinessException("Only a draft can be published");
        if (t.getSubmissionDeadline() == null)
            throw new BusinessException("Set a submission deadline");
        if (t.getOpeningAt() == null) t.setOpeningAt(t.getSubmissionDeadline());
        validateDates(t);
        if (t.getScopeEn() == null || t.getScopeEn().isBlank())
            throw new BusinessException("Describe the scope of work");
        if (t.getCategory().getKind() == MarketCategory.Kind.SERVICE
                && t.getCategory().getSlug().startsWith("construction")
                && t.getDocuments().isEmpty()) {
            throw new BusinessException(
                    "Attach at least one document (drawings, BoQ or terms) for a construction tender");
        }
        t.setStatus(Tender.Status.OPEN);
        t.setPublishedAt(LocalDateTime.now());
        TenderService.record(t, Tender.Status.OPEN, "Published");
        Tender saved = tenders.save(t);
        matcher.notifyPending(saved);
        int invited = matcher.inviteEligible(saved);
        log.info(
                "Tender {} published; {} organizations auto-invited",
                saved.getReference(),
                invited);
        return toResponse(saved, true);
    }

    @Override
    @Transactional
    public TenderResponse cancel(UUID id, String reason) {
        Tender t = UserContext.isAdmin() && !isOwner(load(id)) ? load(id) : loadOwn(id);
        if (t.getStatus() == Tender.Status.AWARDED || t.getStatus() == Tender.Status.CANCELLED)
            throw new BusinessException("The tender is already closed");
        t.setStatus(Tender.Status.CANCELLED);
        t.setCancelReason(MarketQuoteService.trim(reason, 500));
        TenderService.record(t, Tender.Status.CANCELLED, reason);
        tenders.save(t);
        for (TenderBid b : bids.findByTenderIdOrderBySubmittedAtAsc(t.getId())) {
            if (b.isLive())
                notifier.bidOutcome(
                        t,
                        b.getBidder(),
                        TenderBid.Status.REJECTED,
                        "the tender was cancelled" + (reason != null ? " (" + reason + ")" : ""));
        }
        return toResponse(t, true);
    }

    /**
     * Closes submissions now (before the deadline) and opens the bids at once if opening is due.
     */
    @Override
    @Transactional
    public TenderResponse close(UUID id) {
        Tender t = loadOwn(id);
        if (t.getStatus() != Tender.Status.OPEN)
            throw new BusinessException("Only an open tender can be closed");
        t.setSubmissionDeadline(LocalDateTime.now());
        closeSubmissions(t);
        return toResponse(t, true);
    }

    /**
     * Takes bids again on a tender whose deadline passed: a new deadline, and the bids are sealed
     * until it. Once bids have been opened and read, the prices are known to the developer, and
     * letting others bid after that would not be a fair tender: such a tender is cancelled and
     * posted again instead. With no bid received there is nothing to protect, so it can be reopened
     * whatever its state.
     */
    @Override
    @Transactional
    public TenderResponse reopen(
            UUID id, LocalDateTime submissionDeadline, LocalDateTime openingAt) {
        Tender t = loadOwn(id);
        if (t.getStatus() != Tender.Status.CLOSED
                && t.getStatus() != Tender.Status.UNDER_EVALUATION)
            throw new BusinessException(
                    "Only a tender whose deadline has passed and that is not awarded or cancelled"
                            + " can be reopened");
        long received =
                bids.countByTenderIdAndStatusIn(
                        t.getId(),
                        List.of(
                                TenderBid.Status.SUBMITTED,
                                TenderBid.Status.SHORTLISTED,
                                TenderBid.Status.REJECTED));
        if (t.isOpened() && received > 0)
            throw new BusinessException(
                    "The bids of this tender have been opened, so it cannot take new bids. Cancel it"
                            + " and post it again.");
        if (submissionDeadline == null)
            throw new BusinessException("Set a new submission deadline");
        if (submissionDeadline.isBefore(LocalDateTime.now().plusHours(24)))
            throw new BusinessException("The submission deadline must be at least 24 hours away");
        t.setSubmissionDeadline(submissionDeadline);
        t.setOpeningAt(openingAt == null ? submissionDeadline : openingAt);
        // Dates that only made sense for the first round are dropped rather than left in the past.
        if (t.getQuestionsDeadline() != null
                && !t.getQuestionsDeadline().isAfter(LocalDateTime.now()))
            t.setQuestionsDeadline(null);
        if (t.getExpectedAwardAt() != null
                && t.getExpectedAwardAt().isBefore(submissionDeadline.toLocalDate()))
            t.setExpectedAwardAt(null);
        validateDates(t);
        t.setOpenedAt(null);
        t.setStatus(Tender.Status.OPEN);
        TenderService.record(t, Tender.Status.OPEN, "Reopened for bids");
        Tender saved = tenders.save(t);
        // Everyone invited the first time is told it takes bids again and until when (in the app
        // and by email). A company that fits only now is invited as on a first publish, and gets
        // the invitation, not both messages.
        for (TenderInvitation i : invitations.findByTenderIdOrderByCreatedAtAsc(saved.getId()))
            notifier.tenderReopened(saved, i.getOrganization());
        matcher.notifyPending(saved);
        matcher.inviteEligible(saved);
        return toResponse(saved, true);
    }

    @Override
    @Transactional
    public TenderResponse invite(UUID id, List<UUID> organizationIds) {
        Tender t = loadOwn(id);
        if (t.getStatus() != Tender.Status.OPEN && t.getStatus() != Tender.Status.DRAFT)
            throw new BusinessException("Invitations can only be sent while the tender is open");
        for (UUID orgId : organizationIds) {
            Organization org =
                    organizations
                            .findById(orgId)
                            .orElseThrow(
                                    () -> new ResourceNotFoundException("Organization", orgId));
            matcher.invite(
                    t, org, TenderInvitation.Source.MANUAL, t.getStatus() == Tender.Status.OPEN);
        }
        return toResponse(t, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvitationResponse> invitationsOf(UUID id) {
        Tender t = loadOwn(id);
        Set<UUID> submitted = new HashSet<>();
        bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).stream()
                .filter(TenderBid::isLive)
                .forEach(b -> submitted.add(b.getBidder().getId()));
        return invitations.findByTenderIdOrderByCreatedAtAsc(t.getId()).stream()
                .map(
                        i ->
                                InvitationResponse.builder()
                                        .id(i.getId())
                                        .organizationId(i.getOrganization().getId())
                                        .organizationName(i.getOrganization().getName())
                                        .organizationType(i.getOrganization().getType())
                                        .verificationLevel(
                                                i.getOrganization().getVerificationLevel() != null
                                                        ? i.getOrganization()
                                                                .getVerificationLevel()
                                                                .name()
                                                        : null)
                                        .source(i.getSource())
                                        .notifiedAt(i.getNotifiedAt())
                                        .viewedAt(i.getViewedAt())
                                        .declinedAt(i.getDeclinedAt())
                                        .bidSubmitted(
                                                submitted.contains(i.getOrganization().getId()))
                                        .build())
                .toList();
    }

    @Override
    @Transactional
    public TenderResponse answer(UUID id, UUID questionId, String answer, boolean publish) {
        Tender t = loadOwn(id);
        TenderQuestion q =
                questions
                        .findById(questionId)
                        .filter(x -> x.getTender().getId().equals(t.getId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Question", questionId));
        q.setAnswer(MarketQuoteService.trim(answer, 8000));
        q.setAnsweredAt(LocalDateTime.now());
        q.setPublished(publish);
        questions.save(q);
        notifier.questionAnswered(t, q.getOrganization());
        return toResponse(t, true);
    }

    @Override
    @Transactional
    public TenderResponse addDocuments(UUID id, List<MultipartFile> files, List<String> captions) {
        Tender t = loadOwn(id);
        if (t.getStatus() != Tender.Status.DRAFT && t.getStatus() != Tender.Status.OPEN)
            throw new BusinessException("Documents can no longer be changed");
        if (files == null || files.isEmpty())
            throw new BusinessException("Choose at least one file");
        if (t.getDocuments().size() + files.size() > MAX_DOCS)
            throw new BusinessException("At most " + MAX_DOCS + " documents per tender");
        int next =
                t.getDocuments().stream()
                                .mapToInt(
                                        d -> d.getDisplayOrder() == null ? 0 : d.getDisplayOrder())
                                .max()
                                .orElse(-1)
                        + 1;
        for (int i = 0; i < files.size(); i++) {
            MultipartFile f = files.get(i);
            if (f.isEmpty()) continue;
            if (f.getSize() > MAX_DOC_BYTES)
                throw new BusinessException("Documents are limited to 50 MB");
            String url = storage.save(f, "private/tenders/" + t.getId());
            t.getDocuments()
                    .add(
                            MediaAttachment.builder()
                                    .tender(t)
                                    .imageUrl(url)
                                    .contentType(f.getContentType())
                                    .fileName(f.getOriginalFilename())
                                    .caption(
                                            captions != null && i < captions.size()
                                                    ? captions.get(i)
                                                    : null)
                                    .displayOrder(next + i)
                                    .isPrimary(false)
                                    .mediaKind(MediaAttachment.MediaKind.IMAGE)
                                    .build());
        }
        return toResponse(tenders.save(t), true);
    }

    @Override
    @Transactional
    public TenderResponse removeDocument(UUID id, UUID docId) {
        Tender t = loadOwn(id);
        MediaAttachment d =
                t.getDocuments().stream()
                        .filter(x -> x.getId().equals(docId))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Document", docId));
        t.getDocuments().remove(d);
        storage.deleteByUrl(d.getImageUrl());
        return toResponse(tenders.save(t), true);
    }

    // ------------------------------------------------------------------ evaluation

    /** Bids as the developer sees them: sealed (count and bidder names only) until opening. */
    @Override
    @Transactional(readOnly = true)
    public List<BidResponse> bidsOf(UUID id) {
        Tender t = UserContext.isAdmin() && !isOwner(load(id)) ? load(id) : loadOwn(id);
        return bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).stream()
                .filter(TenderBid::isLive)
                .map(b -> toBid(b, t.isOpened()))
                .sorted(
                        Comparator.comparing(
                                        (BidResponse b) ->
                                                b.getScoreTotal() == null
                                                        ? BigDecimal.ZERO
                                                        : b.getScoreTotal())
                                .reversed()
                                .thenComparing(
                                        b ->
                                                b.getTotalAmount() == null
                                                        ? BigDecimal.ZERO
                                                        : b.getTotalAmount()))
                .toList();
    }

    @Override
    @Transactional
    public BidResponse score(UUID id, UUID bidId, ScoreRequest r) {
        Tender t = loadOwn(id);
        requireOpened(t);
        TenderBid b = bidOf(t, bidId);
        if (!b.isLive()) throw new BusinessException("This bid was withdrawn");
        b.setScoreExperience(clamp(r.getExperience()));
        b.setScoreDuration(clamp(r.getDuration()));
        b.setScoreQuality(clamp(r.getQuality()));
        b.setEvaluatorNotes(MarketQuoteService.trim(r.getNotes(), 8000));
        rescore(t);
        return toBid(b, true);
    }

    @Override
    @Transactional
    public BidResponse shortlist(UUID id, UUID bidId, boolean shortlisted) {
        Tender t = loadOwn(id);
        requireOpened(t);
        TenderBid b = bidOf(t, bidId);
        if (b.getStatus() == TenderBid.Status.AWARDED)
            throw new BusinessException("The bid was already awarded");
        b.setStatus(shortlisted ? TenderBid.Status.SHORTLISTED : TenderBid.Status.SUBMITTED);
        bids.save(b);
        if (shortlisted) notifier.bidOutcome(t, b.getBidder(), TenderBid.Status.SHORTLISTED, null);
        return toBid(b, true);
    }

    @Override
    @Transactional
    public BidResponse rejectBid(UUID id, UUID bidId, String reason) {
        Tender t = loadOwn(id);
        requireOpened(t);
        TenderBid b = bidOf(t, bidId);
        if (b.getStatus() == TenderBid.Status.AWARDED)
            throw new BusinessException("The bid was already awarded");
        b.setStatus(TenderBid.Status.REJECTED);
        b.setEvaluatorNotes(MarketQuoteService.trim(reason, 8000));
        bids.save(b);
        notifier.bidOutcome(t, b.getBidder(), TenderBid.Status.REJECTED, reason);
        return toBid(b, true);
    }

    @Override
    @Transactional
    public TenderResponse award(UUID id, AwardRequest r) {
        Tender t = loadOwn(id);
        requireOpened(t);
        if (t.getStatus() == Tender.Status.AWARDED)
            throw new BusinessException("The tender was already awarded");
        TenderBid winner = bidOf(t, r.getBidId());
        if (!winner.isLive() || winner.getStatus() == TenderBid.Status.REJECTED)
            throw new BusinessException("A withdrawn or rejected bid cannot be awarded");
        winner.setStatus(TenderBid.Status.AWARDED);
        t.setAwardedBidId(winner.getId());
        t.setAwardedAt(LocalDateTime.now());
        t.setAwardReason(MarketQuoteService.trim(r.getReason(), 8000));
        t.setStatus(Tender.Status.AWARDED);
        TenderService.record(
                t, Tender.Status.AWARDED, "Awarded to " + winner.getBidder().getName());
        tenders.save(t);
        if (ledgerBook != null) ledgerBook.sync(t);
        notifier.bidOutcome(t, winner.getBidder(), TenderBid.Status.AWARDED, null);
        for (TenderBid b : bids.findByTenderIdOrderBySubmittedAtAsc(t.getId())) {
            if (b == winner || !b.isLive()) continue;
            if (b.getStatus() != TenderBid.Status.REJECTED) b.setStatus(TenderBid.Status.REJECTED);
            notifier.bidOutcome(
                    t, b.getBidder(), TenderBid.Status.REJECTED, r.getMessageToOthers());
        }
        return toResponse(t, true);
    }

    /** Price score: lowest live bid gets 100, others proportionally; total = weighted sum. */
    @Override
    public void rescore(Tender t) {
        List<TenderBid> live =
                bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).stream()
                        .filter(b -> b.isLive() && b.getStatus() != TenderBid.Status.REJECTED)
                        .toList();
        BigDecimal lowest =
                live.stream()
                        .map(TenderBid::getTotalAmount)
                        .filter(Objects::nonNull)
                        .filter(a -> a.signum() > 0)
                        .min(Comparator.naturalOrder())
                        .orElse(null);
        for (TenderBid b : live) {
            BigDecimal price =
                    lowest != null && b.getTotalAmount() != null && b.getTotalAmount().signum() > 0
                            ? lowest.multiply(BigDecimal.valueOf(100))
                                    .divide(b.getTotalAmount(), 2, RoundingMode.HALF_UP)
                            : null;
            b.setScorePrice(price);
            if (t.getEvaluationMethod() == Tender.EvaluationMethod.LOWEST_PRICE) {
                b.setScoreTotal(price);
            } else {
                BigDecimal total = BigDecimal.ZERO;
                total =
                        total.add(weighted(price, t.getWeightPrice()))
                                .add(weighted(b.getScoreExperience(), t.getWeightExperience()))
                                .add(weighted(b.getScoreDuration(), t.getWeightDuration()))
                                .add(weighted(b.getScoreQuality(), t.getWeightQuality()));
                b.setScoreTotal(total.setScale(2, RoundingMode.HALF_UP));
            }
        }
        bids.saveAll(live);
    }

    private static BigDecimal weighted(BigDecimal score, int weight) {
        if (score == null || weight <= 0) return BigDecimal.ZERO;
        return score.multiply(BigDecimal.valueOf(weight))
                .divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal clamp(BigDecimal v) {
        if (v == null) return null;
        return v.max(BigDecimal.ZERO)
                .min(BigDecimal.valueOf(100))
                .setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TenderResponse> adminList(Tender.Status status, String q, int page, int size) {
        Specification<Tender> spec = (root, cq, cb) -> cb.conjunction();
        if (status != null) spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), status));
        if (q != null && !q.isBlank()) {
            String like = "%" + q.trim().toLowerCase() + "%";
            spec =
                    spec.and(
                            (root, cq, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("title")), like),
                                            cb.like(cb.lower(root.get("reference")), like),
                                            cb.like(
                                                    cb.lower(root.get("developer").get("name")),
                                                    like)));
        }
        return tenders.findAll(
                        spec,
                        PageRequest.of(
                                Math.max(0, page),
                                Math.min(Math.max(1, size), 100),
                                Sort.by(Sort.Direction.DESC, "updatedAt")))
                .map(t -> toResponse(t, false));
    }

    // ------------------------------------------------------------------ scheduler hooks

    /**
     * The tender as this transaction knows it. The scheduler loads tenders outside any transaction,
     * so their lazy history could not be read ("could not initialize proxy - no Session") and a
     * tender past its deadline was never closed. Merging (save) returns the managed copy, keeps
     * what the caller changed, and leaves an unloaded history alone; inside a transaction it is the
     * same object. A copy gone stale fails on its version and the next tick tries again.
     */
    private Tender attached(Tender t) {
        return t.getId() == null ? t : tenders.save(t);
    }

    @Override
    @Transactional
    public int inviteNewlyEligible(UUID tenderId) {
        Tender t = load(tenderId);
        if (t.getStatus() != Tender.Status.OPEN || t.getVisibility() != Tender.Visibility.PUBLIC)
            return 0;
        return matcher.inviteEligible(t);
    }

    @Override
    @Transactional
    public void closeSubmissions(Tender given) {
        Tender t = attached(given);
        if (t.getStatus() != Tender.Status.OPEN) return;
        t.setStatus(Tender.Status.CLOSED);
        TenderService.record(t, Tender.Status.CLOSED, "Submission deadline reached");
        tenders.save(t);
        if (t.getOpeningAt() == null || !LocalDateTime.now().isBefore(t.getOpeningAt()))
            openBids(t);
    }

    @Override
    @Transactional
    public void openBids(Tender given) {
        Tender t = attached(given);
        if (t.isOpened()
                || t.getStatus() == Tender.Status.CANCELLED
                || t.getStatus() == Tender.Status.AWARDED) return;
        if (t.getStatus() == Tender.Status.OPEN) {
            t.setStatus(Tender.Status.CLOSED);
            TenderService.record(t, Tender.Status.CLOSED, "Closed at opening");
        }
        t.setOpenedAt(LocalDateTime.now());
        t.setStatus(Tender.Status.UNDER_EVALUATION);
        TenderService.record(t, Tender.Status.UNDER_EVALUATION, "Bids opened");
        tenders.save(t);
        rescore(t);
        long n =
                bids.countByTenderIdAndStatusIn(
                        t.getId(),
                        List.of(TenderBid.Status.SUBMITTED, TenderBid.Status.SHORTLISTED));
        notifier.tenderOpened(t, n);
    }

    // ------------------------------------------------------------------ internals

    private void apply(Tender t, TenderRequest r) {
        MarketCategory cat = categories.load(r.getCategoryId());
        if (!cat.isTenderable())
            throw new BusinessException("Tenders cannot be posted in this category");
        t.setCategory(cat);
        t.setTitle(r.getTitle().trim());
        t.setScopeEn(r.getScopeEn());
        t.setScopeAm(r.getScopeAm());
        t.setSiteLocation(MarketQuoteService.trim(r.getSiteLocation(), 255));
        t.setRegion(MarketQuoteService.trim(r.getRegion(), 120));
        t.setLatitude(r.getLatitude());
        t.setLongitude(r.getLongitude());
        t.setProjectId(r.getProjectId());
        t.setBudgetMin(r.getBudgetMin());
        t.setBudgetMax(r.getBudgetMax());
        if (r.getCurrency() != null && !r.getCurrency().isBlank())
            t.setCurrency(r.getCurrency().trim().toUpperCase(Locale.ROOT));
        t.setBudgetVisible(Boolean.TRUE.equals(r.getBudgetVisible()));
        if (r.getEligibleOrgTypes() != null) t.setEligibleTypes(r.getEligibleOrgTypes());
        if (r.getMinVerification() != null) t.setMinVerification(r.getMinVerification());
        t.setRequiredDocuments(
                r.getRequiredDocuments() == null
                        ? null
                        : String.join(
                                ",",
                                r.getRequiredDocuments().stream()
                                        .map(String::trim)
                                        .filter(s -> !s.isEmpty())
                                        .toList()));
        if (r.getVisibility() != null) t.setVisibility(r.getVisibility());
        if (r.getEvaluationMethod() != null) t.setEvaluationMethod(r.getEvaluationMethod());
        if (t.getEvaluationMethod() == Tender.EvaluationMethod.WEIGHTED) {
            int p = nz(r.getWeightPrice()),
                    e = nz(r.getWeightExperience()),
                    d = nz(r.getWeightDuration()),
                    q = nz(r.getWeightQuality());
            if (p + e + d + q != 100)
                throw new BusinessException("Evaluation weights must add up to 100");
            t.setWeightPrice(p);
            t.setWeightExperience(e);
            t.setWeightDuration(d);
            t.setWeightQuality(q);
        } else {
            t.setWeightPrice(100);
            t.setWeightExperience(0);
            t.setWeightDuration(0);
            t.setWeightQuality(0);
        }
        t.setQuestionsDeadline(r.getQuestionsDeadline());
        t.setSubmissionDeadline(r.getSubmissionDeadline());
        t.setOpeningAt(r.getOpeningAt());
        t.setExpectedAwardAt(r.getExpectedAwardAt());
        if (t.getSubmissionDeadline() != null) validateDates(t);
    }

    private static void validateDates(Tender t) {
        LocalDateTime now = LocalDateTime.now();
        if (t.getSubmissionDeadline() == null)
            throw new BusinessException("Set a submission deadline");
        if (t.getStatus() == Tender.Status.DRAFT
                && t.getSubmissionDeadline().isBefore(now.plusHours(24)))
            throw new BusinessException("The submission deadline must be at least 24 hours away");
        if (t.getQuestionsDeadline() != null
                && t.getQuestionsDeadline().isAfter(t.getSubmissionDeadline()))
            throw new BusinessException("Questions must close before the submission deadline");
        if (t.getOpeningAt() != null && t.getOpeningAt().isBefore(t.getSubmissionDeadline()))
            throw new BusinessException("Bids cannot be opened before the submission deadline");
        if (t.getExpectedAwardAt() != null
                && t.getExpectedAwardAt().isBefore(t.getSubmissionDeadline().toLocalDate()))
            throw new BusinessException(
                    "The expected award date must follow the submission deadline");
    }

    private static int nz(Integer i) {
        return i == null ? 0 : i;
    }

    private void requireOpened(Tender t) {
        if (!t.isOpened())
            throw new BusinessException(
                    "Bids are sealed until "
                            + (t.getOpeningAt() != null
                                    ? t.getOpeningAt()
                                    : "the submission deadline"));
    }

    private TenderBid bidOf(Tender t, UUID bidId) {
        return bids.findById(bidId)
                .filter(b -> b.getTender().getId().equals(t.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Bid", bidId));
    }

    private String newReference() {
        String n;
        do {
            n =
                    "TND-"
                            + Year.now().getValue()
                            + "-"
                            + UUID.randomUUID()
                                    .toString()
                                    .replace("-", "")
                                    .substring(0, 6)
                                    .toUpperCase(Locale.ROOT);
        } while (tenders.existsByReference(n));
        return n;
    }

    @Override
    public Tender load(UUID id) {
        return tenders.findById(id).orElseThrow(() -> new ResourceNotFoundException("Tender", id));
    }

    @Override
    public Tender loadOwn(UUID id) {
        Tender t = load(id);
        if (!isOwner(t))
            throw new ForbiddenOperationException("This tender belongs to another organization");
        return t;
    }

    public static boolean isOwner(Tender t) {
        return UserContext.getCurrentUserOrganizationId()
                .map(o -> o.equals(t.getDeveloper().getId()))
                .orElse(false);
    }

    // ------------------------------------------------------------------ mapping

    @Override
    public TenderResponse toResponse(Tender t, boolean full) {
        MarketCategory c = t.getCategory();
        boolean owner = isOwner(t);
        boolean admin = UserContext.isAdmin();
        UUID myOrg = UserContext.getCurrentUserOrganizationId().orElse(null);
        long bidCount =
                bids.countByTenderIdAndStatusIn(
                        t.getId(),
                        List.of(
                                TenderBid.Status.SUBMITTED,
                                TenderBid.Status.SHORTLISTED,
                                TenderBid.Status.REJECTED,
                                TenderBid.Status.AWARDED));
        String awardedTo =
                t.getAwardedBidId() == null
                        ? null
                        : bids.findById(t.getAwardedBidId())
                                .map(b -> b.getBidder().getName())
                                .orElse(null);
        boolean showBudget = t.isBudgetVisible() || owner || admin;
        TenderResponse.TenderResponseBuilder b =
                TenderResponse.builder()
                        .id(t.getId())
                        .reference(t.getReference())
                        .sample(t.isSample())
                        .developer(listingService.sellerSummary(t.getDeveloper()))
                        .categoryId(c.getId())
                        .categorySlug(c.getSlug())
                        .categoryNameEn(c.getNameEn())
                        .categoryNameAm(c.getNameAm())
                        .title(t.getTitle())
                        .scopeEn(t.getScopeEn())
                        .scopeAm(t.getScopeAm())
                        .siteLocation(t.getSiteLocation())
                        .region(t.getRegion())
                        .latitude(t.getLatitude())
                        .longitude(t.getLongitude())
                        .projectId(owner ? t.getProjectId() : null)
                        .budgetMin(showBudget ? t.getBudgetMin() : null)
                        .budgetMax(showBudget ? t.getBudgetMax() : null)
                        .currency(t.getCurrency())
                        .budgetVisible(t.isBudgetVisible())
                        .eligibleOrgTypes(t.eligibleTypes())
                        .minVerification(t.getMinVerification())
                        .requiredDocuments(t.requiredDocumentList())
                        .visibility(t.getVisibility())
                        .evaluationMethod(t.getEvaluationMethod())
                        .weightPrice(t.getWeightPrice())
                        .weightExperience(t.getWeightExperience())
                        .weightDuration(t.getWeightDuration())
                        .weightQuality(t.getWeightQuality())
                        .status(t.getStatus())
                        .publishedAt(t.getPublishedAt())
                        .questionsDeadline(t.getQuestionsDeadline())
                        .submissionDeadline(t.getSubmissionDeadline())
                        .openingAt(t.getOpeningAt())
                        .expectedAwardAt(t.getExpectedAwardAt())
                        .openedAt(t.getOpenedAt())
                        .awardedAt(t.getAwardedAt())
                        .awardedBidId(t.getAwardedBidId())
                        .awardedTo(awardedTo)
                        .awardReason(t.getAwardReason())
                        .cancelReason(t.getCancelReason())
                        .acceptingBids(t.acceptsBids())
                        .bidCount(t.isOpened() || owner || admin ? bidCount : 0)
                        .invitationCount(invitations.countByTenderId(t.getId()))
                        .viewCount(t.getViewCount())
                        .documents(
                                t.getDocuments().stream()
                                        .map(
                                                d ->
                                                        DocumentResponse.builder()
                                                                .id(d.getId())
                                                                .fileName(d.getFileName())
                                                                .contentType(d.getContentType())
                                                                .caption(d.getCaption())
                                                                .url(
                                                                        "/api/v1/market/tenders/"
                                                                                + t.getId()
                                                                                + "/documents/"
                                                                                + d.getId())
                                                                .build())
                                        .toList())
                        .createdAt(t.getCreatedAt())
                        .updatedAt(t.getUpdatedAt());
        if (full) {
            b.questions(
                    questions.findByTenderIdOrderByAskedAtAsc(t.getId()).stream()
                            .filter(
                                    q ->
                                            owner
                                                    || admin
                                                    || q.isPublished()
                                                    || (myOrg != null
                                                            && myOrg.equals(
                                                                    q.getOrganization().getId())))
                            .map(
                                    q ->
                                            QuestionResponse.builder()
                                                    .id(q.getId())
                                                    .organizationName(
                                                            owner || admin
                                                                    ? q.getOrganization().getName()
                                                                    : null)
                                                    .mine(
                                                            myOrg != null
                                                                    && myOrg.equals(
                                                                            q.getOrganization()
                                                                                    .getId()))
                                                    .question(q.getQuestion())
                                                    .answer(q.getAnswer())
                                                    .askedAt(q.getAskedAt())
                                                    .answeredAt(q.getAnsweredAt())
                                                    .published(q.isPublished())
                                                    .build())
                            .toList());
            b.eligibility(eligibilityFor(t));
            if (myOrg != null && !owner)
                bids.findByTenderIdAndBidderId(t.getId(), myOrg)
                        .ifPresent(x -> b.myBid(toBid(x, true)));
        }
        return b.build();
    }

    @Override
    public Eligibility eligibilityFor(Tender t) {
        UUID userId = UserContext.getCurrentUserIdOrNull();
        UUID orgId = UserContext.getCurrentUserOrganizationId().orElse(null);
        Eligibility.EligibilityBuilder e =
                Eligibility.builder().signedIn(userId != null).hasOrganization(orgId != null);
        if (orgId == null)
            return e.canBid(false)
                    .reason(
                            userId == null
                                    ? "Sign in with a company account to bid"
                                    : "Your account is not linked to a company")
                    .build();
        Organization org = organizations.findById(orgId).orElse(null);
        if (org == null) return e.canBid(false).reason("Organization not found").build();
        boolean owner = org.getId().equals(t.getDeveloper().getId());
        boolean invited =
                invitations
                        .findByTenderIdAndOrganizationId(t.getId(), orgId)
                        .map(i -> i.getDeclinedAt() == null)
                        .orElse(false);
        boolean type = t.eligibleTypes().contains(org.getType());
        boolean ver =
                org.getVerificationLevel() != null
                        && org.getVerificationLevel().ordinal() >= t.getMinVerification().ordinal();
        e.owner(owner).invited(invited).typeEligible(type).verificationEligible(ver);
        if (owner) return e.canBid(false).reason("This is your own tender").build();
        if (org.getStatus() != Organization.OrganizationStatus.APPROVED)
            return e.canBid(false).reason("Your company must be approved first").build();
        if (!type && !invited)
            return e.canBid(false)
                    .reason(
                            "This tender is open to "
                                    + String.join(
                                            ", ",
                                            t.eligibleTypes().stream()
                                                    .map(
                                                            x ->
                                                                    x.name()
                                                                            .toLowerCase()
                                                                            .replace('_', ' '))
                                                    .toList()))
                    .build();
        if (!ver && !invited)
            return e.canBid(false)
                    .reason(
                            "Requires "
                                    + t.getMinVerification().name().toLowerCase()
                                    + " verification of your company documents")
                    .build();
        if (t.getVisibility() == Tender.Visibility.INVITED && !invited)
            return e.canBid(false).reason("Bidding is by invitation only").build();
        if (!t.acceptsBids()) return e.canBid(false).reason("Submissions are closed").build();
        return e.canBid(true).build();
    }

    @Override
    public BidResponse toBid(TenderBid b, boolean unsealed) {
        Tender t = b.getTender();
        BidResponse.BidResponseBuilder r =
                BidResponse.builder()
                        .id(b.getId())
                        .tenderId(t.getId())
                        .tenderReference(t.getReference())
                        .tenderTitle(t.getTitle())
                        .bidder(listingService.sellerSummary(b.getBidder()))
                        .status(b.getStatus())
                        .versionNo(b.getVersionNo())
                        .submittedAt(b.getSubmittedAt())
                        .unsealed(unsealed)
                        .currency(b.getCurrency())
                        .updatedAt(b.getUpdatedAt());
        if (unsealed) {
            r.totalAmount(b.getTotalAmount())
                    .vatInclusive(b.isVatInclusive())
                    .durationDays(b.getDurationDays())
                    .startAvailableFrom(b.getStartAvailableFrom())
                    .validityDays(b.getValidityDays())
                    .methodology(b.getMethodology())
                    .team(b.getTeam())
                    .referencesText(b.getReferencesText())
                    .items(
                            b.getItems().stream()
                                    .map(
                                            i ->
                                                    BidItemResponse.builder()
                                                            .id(i.getId())
                                                            .description(i.getDescription())
                                                            .unit(i.getUnit())
                                                            .quantity(i.getQuantity())
                                                            .unitPrice(i.getUnitPrice())
                                                            .lineTotal(i.getLineTotal())
                                                            .build())
                                    .toList())
                    .versions(
                            b.getVersions().stream()
                                    .map(
                                            v ->
                                                    BidVersionResponse.builder()
                                                            .versionNo(v.getVersionNo())
                                                            .totalAmount(v.getTotalAmount())
                                                            .durationDays(v.getDurationDays())
                                                            .submittedAt(v.getSubmittedAt())
                                                            .build())
                                    .toList())
                    .scorePrice(b.getScorePrice())
                    .scoreExperience(b.getScoreExperience())
                    .scoreDuration(b.getScoreDuration())
                    .scoreQuality(b.getScoreQuality())
                    .scoreTotal(b.getScoreTotal())
                    .evaluatorNotes(b.getEvaluatorNotes());
        } else {
            r.items(List.of()).versions(List.of());
        }
        return r.build();
    }
}
