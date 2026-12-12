package com.housingplatform.market.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.market.domain.*;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.repository.*;
import com.housingplatform.market.service.MarketNotifier;
import com.housingplatform.market.service.MarketQuoteService;
import com.housingplatform.market.service.TenderBidService;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link TenderBidService}. */
@Service
@RequiredArgsConstructor
public class TenderBidServiceImpl implements TenderBidService {

    private final TenderRepository tenders;
    private final TenderBidRepository bids;
    private final TenderInvitationRepository invitations;
    private final TenderQuestionRepository questions;
    private final TenderBidderPrefsRepository prefs;
    private final OrganizationRepository organizations;
    private final TenderService tenderService;
    private final MarketNotifier notifier;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public Organization bidderOrganization() {
        UUID orgId =
                UserContext.getCurrentUserOrganizationId()
                        .orElseThrow(
                                () ->
                                        new ForbiddenOperationException(
                                                "Your account is not linked to an organization"));
        return organizations
                .findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization", orgId));
    }

    /** Tenders the organization was invited to, plus any it has a bid on. */
    @Override
    @Transactional(readOnly = true)
    public List<TenderResponse> invited() {
        Organization org = bidderOrganization();
        Map<UUID, Tender> out = new LinkedHashMap<>();
        invitations
                .findByOrganizationIdOrderByCreatedAtDesc(org.getId())
                .forEach(
                        i -> {
                            if (i.getTender().getStatus() != Tender.Status.DRAFT)
                                out.put(i.getTender().getId(), i.getTender());
                        });
        bids.findByBidderIdOrderByUpdatedAtDesc(org.getId())
                .forEach(b -> out.putIfAbsent(b.getTender().getId(), b.getTender()));
        return out.values().stream().map(t -> tenderService.toResponse(t, false)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BidResponse> myBids() {
        Organization org = bidderOrganization();
        return bids.findByBidderIdOrderByUpdatedAtDesc(org.getId()).stream()
                .map(b -> tenderService.toBid(b, true))
                .toList();
    }

    @Override
    @Transactional
    public TenderResponse decline(UUID tenderId) {
        Organization org = bidderOrganization();
        TenderInvitation i =
                invitations
                        .findByTenderIdAndOrganizationId(tenderId, org.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Invitation", tenderId));
        i.setDeclinedAt(LocalDateTime.now());
        invitations.save(i);
        return tenderService.toResponse(i.getTender(), true);
    }

    @Override
    @Transactional
    public BidResponse draft(UUID tenderId) {
        Organization org = bidderOrganization();
        Tender t = visible(tenderId);
        TenderBid b = bids.findByTenderIdAndBidderId(t.getId(), org.getId()).orElse(null);
        if (b == null) {
            requireCanBid(t);
            b =
                    bids.save(
                            TenderBid.builder()
                                    .tender(t)
                                    .bidder(org)
                                    .currency(t.getCurrency())
                                    .build());
        }
        return tenderService.toBid(b, true);
    }

    @Override
    @Transactional
    public BidResponse saveDraft(UUID tenderId, BidRequest r) {
        Organization org = bidderOrganization();
        Tender t = visible(tenderId);
        requireCanBid(t);
        TenderBid b =
                bids.findByTenderIdAndBidderId(t.getId(), org.getId())
                        .orElseGet(
                                () ->
                                        TenderBid.builder()
                                                .tender(t)
                                                .bidder(org)
                                                .currency(t.getCurrency())
                                                .build());
        if (b.getStatus() == TenderBid.Status.AWARDED || b.getStatus() == TenderBid.Status.REJECTED)
            throw new BusinessException("This bid is closed");
        apply(b, r);
        return tenderService.toBid(bids.save(b), true);
    }

    /** Submits the current draft; a resubmission keeps the previous version. */
    @Override
    @Transactional
    public BidResponse submit(UUID tenderId, BidRequest r) {
        Organization org = bidderOrganization();
        Tender t = visible(tenderId);
        requireCanBid(t);
        TenderBid b =
                bids.findByTenderIdAndBidderId(t.getId(), org.getId())
                        .orElseGet(
                                () ->
                                        TenderBid.builder()
                                                .tender(t)
                                                .bidder(org)
                                                .currency(t.getCurrency())
                                                .build());
        if (b.getStatus() == TenderBid.Status.AWARDED || b.getStatus() == TenderBid.Status.REJECTED)
            throw new BusinessException("This bid is closed");
        // Keep the previous submission before the new values replace it.
        if (b.getStatus() == TenderBid.Status.SUBMITTED
                || b.getStatus() == TenderBid.Status.SHORTLISTED) {
            b.getVersions()
                    .add(
                            TenderBidVersion.builder()
                                    .bid(b)
                                    .versionNo(b.getVersionNo())
                                    .totalAmount(b.getTotalAmount())
                                    .durationDays(b.getDurationDays())
                                    .submittedAt(b.getSubmittedAt())
                                    .snapshot(snapshot(b))
                                    .build());
        }
        if (r != null) apply(b, r);
        if (b.getTotalAmount() == null || b.getTotalAmount().signum() <= 0)
            throw new BusinessException("Enter the total bid amount");
        if (b.getDurationDays() == null || b.getDurationDays() <= 0)
            throw new BusinessException("Enter the execution duration in days");
        boolean first = b.getSubmittedAt() == null;
        b.setVersionNo(b.getVersionNo() + 1);
        b.setSubmittedAt(LocalDateTime.now());
        b.setSubmittedByUserId(UserContext.getCurrentUserIdOrNull());
        b.setStatus(TenderBid.Status.SUBMITTED);
        b.setWithdrawnAt(null);
        TenderBid saved = bids.save(b);
        if (first) notifier.bidReceived(t, org);
        return tenderService.toBid(saved, true);
    }

    @Override
    @Transactional
    public BidResponse withdraw(UUID tenderId) {
        Organization org = bidderOrganization();
        Tender t = visible(tenderId);
        TenderBid b =
                bids.findByTenderIdAndBidderId(t.getId(), org.getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Bid", tenderId));
        if (!b.isLive()) throw new BusinessException("There is no submitted bid to withdraw");
        if (t.isOpened()) throw new BusinessException("Bids cannot be withdrawn after opening");
        b.setStatus(TenderBid.Status.WITHDRAWN);
        b.setWithdrawnAt(LocalDateTime.now());
        return tenderService.toBid(bids.save(b), true);
    }

    @Override
    @Transactional
    public TenderResponse ask(UUID tenderId, String question) {
        Organization org = bidderOrganization();
        Tender t = visible(tenderId);
        if (t.getStatus() != Tender.Status.OPEN)
            throw new BusinessException("Questions are only taken while the tender is open");
        if (t.getQuestionsDeadline() != null
                && LocalDateTime.now().isAfter(t.getQuestionsDeadline()))
            throw new BusinessException("The deadline for questions has passed");
        if (question == null || question.isBlank())
            throw new BusinessException("Write your question");
        questions.save(
                TenderQuestion.builder()
                        .tender(t)
                        .organization(org)
                        .askedByUserId(UserContext.getCurrentUserIdOrNull())
                        .question(question.trim())
                        .build());
        return tenderService.toResponse(t, true);
    }

    @Override
    @Transactional(readOnly = true)
    public PrefsResponse prefs() {
        Organization org = bidderOrganization();
        TenderBidderPrefs p = prefs.findById(org.getId()).orElse(null);
        return PrefsResponse.builder()
                .autoInvite(p == null || p.isAutoInvite())
                .categoryIds(p == null ? List.of() : p.categories())
                .build();
    }

    @Override
    @Transactional
    public PrefsResponse savePrefs(PrefsRequest r) {
        Organization org = bidderOrganization();
        TenderBidderPrefs p =
                prefs.findById(org.getId())
                        .orElseGet(
                                () ->
                                        TenderBidderPrefs.builder()
                                                .organizationId(org.getId())
                                                .build());
        if (r.getAutoInvite() != null) p.setAutoInvite(r.getAutoInvite());
        if (r.getCategoryIds() != null)
            p.setCategoryIds(
                    String.join(",", r.getCategoryIds().stream().map(UUID::toString).toList()));
        p.setUpdatedAt(LocalDateTime.now());
        prefs.save(p);
        return prefs();
    }

    // ------------------------------------------------------------------ internals

    private Tender visible(UUID tenderId) {
        Tender t = tenderService.load(tenderId);
        if (!tenderService.canSee(t)) throw new ResourceNotFoundException("Tender", tenderId);
        return t;
    }

    private void requireCanBid(Tender t) {
        Eligibility e = tenderService.eligibilityFor(t);
        if (!e.isCanBid()) throw new BusinessException(e.getReason());
    }

    private static void apply(TenderBid b, BidRequest r) {
        b.setTotalAmount(r.getTotalAmount());
        if (r.getVatInclusive() != null) b.setVatInclusive(r.getVatInclusive());
        b.setDurationDays(r.getDurationDays());
        b.setStartAvailableFrom(r.getStartAvailableFrom());
        b.setValidityDays(r.getValidityDays());
        b.setMethodology(MarketQuoteService.trim(r.getMethodology(), 20000));
        b.setTeam(MarketQuoteService.trim(r.getTeam(), 20000));
        b.setReferencesText(MarketQuoteService.trim(r.getReferencesText(), 20000));
        if (r.getItems() != null) {
            b.getItems().clear();
            int i = 0;
            BigDecimal sum = BigDecimal.ZERO;
            for (BidItemRequest it : r.getItems()) {
                if (it.getDescription() == null || it.getDescription().isBlank()) continue;
                BigDecimal line =
                        it.getQuantity() != null && it.getUnitPrice() != null
                                ? it.getQuantity()
                                        .multiply(it.getUnitPrice())
                                        .setScale(2, RoundingMode.HALF_UP)
                                : null;
                if (line != null) sum = sum.add(line);
                b.getItems()
                        .add(
                                TenderBidItem.builder()
                                        .bid(b)
                                        .description(
                                                MarketQuoteService.trim(it.getDescription(), 500))
                                        .unit(MarketQuoteService.trim(it.getUnit(), 40))
                                        .quantity(it.getQuantity())
                                        .unitPrice(it.getUnitPrice())
                                        .lineTotal(line)
                                        .sortOrder(i++)
                                        .build());
            }
            if (b.getTotalAmount() == null && sum.signum() > 0) b.setTotalAmount(sum);
        }
    }

    private String snapshot(TenderBid b) {
        try {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("totalAmount", b.getTotalAmount());
            m.put("durationDays", b.getDurationDays());
            m.put("validityDays", b.getValidityDays());
            m.put("methodology", b.getMethodology());
            m.put(
                    "items",
                    b.getItems().stream()
                            .map(
                                    i ->
                                            Map.of(
                                                    "description",
                                                    i.getDescription(),
                                                    "quantity",
                                                    String.valueOf(i.getQuantity()),
                                                    "unitPrice",
                                                    String.valueOf(i.getUnitPrice())))
                            .toList());
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return null;
        }
    }
}
