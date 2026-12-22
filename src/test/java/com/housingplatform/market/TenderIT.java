package com.housingplatform.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.market.dto.MarketDtos.ListingRequest;
import com.housingplatform.market.dto.TenderBoardFilters;
import com.housingplatform.market.dto.TenderDtos.*;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.TenderBidService;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Tender state machine, auto-invitation matching, sealed bids, versioning, scoring and award. */
class TenderIT extends BaseIntegrationTest {

    @org.springframework.boot.test.mock.mockito.SpyBean
    private com.housingplatform.market.service.MarketNotifier notifier;

    @Autowired MarketCategoryService categories;
    @Autowired MarketListingService listings;
    @Autowired TenderService tenders;
    @Autowired jakarta.persistence.EntityManager entityManager;
    @Autowired com.housingplatform.market.repository.TenderRepository tenderRepository;
    @Autowired TenderBidService bids;
    @Autowired OrganizationRepository organizations;
    @Autowired SponsorshipRepository sponsorships;
    @Autowired SponsorshipApplicationRepository sponsorshipApplications;

    private Organization developer;
    private Organization contractorA; // verified, lists in the category -> invited
    private Organization contractorB; // verified, no listing, opted in -> invited
    private Organization contractorC; // unverified -> not invited
    private Organization supplier; // wrong type -> not invited

    @BeforeEach
    void setUp() {
        categories.seedIfMissing();
        developer =
                organizations.save(
                        org(
                                "Ayat Real Estate",
                                Organization.OrganizationType.REAL_ESTATE_COMPANY,
                                true));
        contractorA =
                organizations.save(
                        org("Alpha Builders", Organization.OrganizationType.CONTRACTOR, true));
        MarketTestSupport.sponsor(sponsorships, sponsorshipApplications, contractorA);
        contractorB =
                organizations.save(
                        org("Beta Civil", Organization.OrganizationType.CONTRACTOR, true));
        contractorC =
                organizations.save(
                        org("Gamma Works", Organization.OrganizationType.CONTRACTOR, false));
        supplier =
                organizations.save(
                        org("Derba Distributors", Organization.OrganizationType.SUPPLIER, true));

        actAs(contractorA);
        ListingRequest l = new ListingRequest();
        l.setCategoryId(categories.loadBySlug("services-structural").getId());
        l.setTitle("Structural works for mid-rise buildings");
        l.setPriceModel(MarketListing.PriceModel.ON_REQUEST);
        l.setServiceArea("Addis Ababa");
        l.setPublish(true);
        assertThat(listings.create(l).getStatus()).isEqualTo(MarketListing.Status.PUBLISHED);

        actAs(contractorB);
        PrefsRequest p = new PrefsRequest();
        p.setCategoryIds(List.of(categories.loadBySlug("services-structural").getId()));
        bids.savePrefs(p);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static Organization org(
            String name, Organization.OrganizationType type, boolean verified) {
        Organization.OrganizationBuilder b =
                Organization.builder()
                        .name(name)
                        .registrationNumber("REG-" + UUID.randomUUID())
                        .type(type)
                        .status(Organization.OrganizationStatus.APPROVED)
                        .city("Addis Ababa");
        if (verified)
            b.businessRegistration("doc")
                    .license("doc")
                    .vatRegistration("doc")
                    .tinRegistration("doc")
                    .businessRegistrationNumber("1")
                    .licenseNumber("2")
                    .vatNumber("3")
                    .tinNumber("4");
        return b.build();
    }

    private void actAs(Organization org) {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(UUID.randomUUID().toString())
                        .claim("organization_id", org.getId().toString())
                        .claim("scope", "supplier")
                        .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(jwt, null, "ROLE_SUPPLIER"));
    }

    private TenderRequest tender(String title, LocalDateTime deadline) {
        TenderRequest r = new TenderRequest();
        r.setCategoryId(categories.loadBySlug("services-structural").getId());
        r.setTitle(title);
        r.setScopeEn("Structural frame for a G+7 apartment block in Bole.");
        r.setSiteLocation("Bole, Addis Ababa");
        r.setRegion("Addis Ababa");
        r.setBudgetMin(new BigDecimal("40000000"));
        r.setBudgetMax(new BigDecimal("55000000"));
        r.setBudgetVisible(false);
        r.setEligibleOrgTypes(List.of(Organization.OrganizationType.CONTRACTOR));
        r.setMinVerification(Organization.VerificationLevel.HALF);
        r.setEvaluationMethod(Tender.EvaluationMethod.WEIGHTED);
        r.setWeightPrice(60);
        r.setWeightExperience(20);
        r.setWeightDuration(10);
        r.setWeightQuality(10);
        r.setQuestionsDeadline(deadline.minusDays(2));
        r.setSubmissionDeadline(deadline);
        return r;
    }

    private BidRequest bid(String amount, int days) {
        BidRequest b = new BidRequest();
        b.setTotalAmount(new BigDecimal(amount));
        b.setDurationDays(days);
        b.setValidityDays(90);
        b.setMethodology("Cast in situ, two tower cranes.");
        BidItemRequest i = new BidItemRequest();
        i.setDescription("Concrete C25");
        i.setUnit("m3");
        i.setQuantity(new BigDecimal("1200"));
        i.setUnitPrice(new BigDecimal("9500"));
        b.setItems(List.of(i));
        return b;
    }

    @Test
    void publishInvitesExactlyTheEligibleOrganizations() {
        actAs(developer);
        TenderResponse t =
                tenders.create(
                        tender("Structural works, Bole G+7", LocalDateTime.now().plusDays(14)));
        assertThat(t.getReference()).startsWith("TND-");
        assertThat(t.getStatus()).isEqualTo(Tender.Status.DRAFT);
        TenderResponse open = tenders.publish(t.getId());
        assertThat(open.getStatus()).isEqualTo(Tender.Status.OPEN);
        assertThat(open.getOpeningAt()).isEqualTo(open.getSubmissionDeadline());
        List<InvitationResponse> inv = tenders.invitationsOf(t.getId());
        assertThat(inv)
                .extracting(InvitationResponse::getOrganizationId)
                .containsExactlyInAnyOrder(contractorA.getId(), contractorB.getId());

        // A verified contractor that does not list here can be invited by hand.
        Organization delta =
                organizations.save(
                        org("Delta Build", Organization.OrganizationType.CONTRACTOR, true));
        tenders.invite(t.getId(), List.of(delta.getId()));
        assertThat(tenders.invitationsOf(t.getId())).hasSize(3);

        // The public board lists it; the budget stays hidden from others.
        SecurityContextHolder.clearContext();
        TenderResponse pub = tenders.publicDetail(t.getReference());
        assertThat(pub.getBudgetMin()).isNull();
        assertThat(pub.getEligibility().isCanBid()).isFalse();
        assertThat(
                        tenders.board(
                                        new TenderBoardFilters(
                                                "construction-services", null, null, null),
                                        0,
                                        10)
                                .getTotalElements())
                .isEqualTo(1);

        actAs(contractorC);
        assertThat(tenders.publicDetail(t.getReference()).getEligibility().getReason())
                .contains("verification");
        actAs(supplier);
        assertThat(tenders.publicDetail(t.getReference()).getEligibility().isTypeEligible())
                .isFalse();
    }

    @Test
    void bidsStaySealedUntilOpeningThenAreScoredAndAwarded() {
        actAs(developer);
        TenderResponse t =
                tenders.publish(
                        tenders.create(
                                        tender(
                                                "Structural works, CMC",
                                                LocalDateTime.now().plusDays(10)))
                                .getId());

        actAs(contractorA);
        BidResponse a = bids.submit(t.getId(), bid("48000000", 300));
        assertThat(a.getStatus()).isEqualTo(TenderBid.Status.SUBMITTED);
        assertThat(a.getVersionNo()).isEqualTo(1);
        BidResponse a2 = bids.submit(t.getId(), bid("46500000", 280));
        assertThat(a2.getVersionNo()).isEqualTo(2);
        assertThat(a2.getVersions()).hasSize(1);
        assertThat(a2.getVersions().get(0).getTotalAmount()).isEqualByComparingTo("48000000");
        bids.ask(t.getId(), "Is the tower crane supplied by the client?");

        actAs(contractorB);
        bids.submit(t.getId(), bid("52000000", 240));
        assertThat(bids.invited()).extracting(TenderResponse::getId).contains(t.getId());

        actAs(contractorC);
        assertThatThrownBy(() -> bids.submit(t.getId(), bid("1", 1)))
                .isInstanceOf(BusinessException.class);

        actAs(developer);
        List<BidResponse> sealed = tenders.bidsOf(t.getId());
        assertThat(sealed).hasSize(2);
        assertThat(sealed)
                .allSatisfy(
                        b -> {
                            assertThat(b.isUnsealed()).isFalse();
                            assertThat(b.getTotalAmount()).isNull();
                            assertThat(b.getItems()).isEmpty();
                        });
        assertThatThrownBy(() -> tenders.award(t.getId(), award(sealed.get(0).getId())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("sealed");
        TenderResponse withQ = tenders.mineOne(t.getId());
        assertThat(withQ.getQuestions()).hasSize(1);
        tenders.answer(
                t.getId(),
                withQ.getQuestions().get(0).getId(),
                "No, the contractor supplies all plant.",
                true);

        // Deadline reached and opening time passed: the scheduler opens the bids.
        Tender entity = tenders.load(t.getId());
        entity.setOpeningAt(LocalDateTime.now().minusMinutes(1));
        tenders.closeSubmissions(entity);
        assertThat(tenders.load(t.getId()).getStatus()).isEqualTo(Tender.Status.UNDER_EVALUATION);

        List<BidResponse> opened = tenders.bidsOf(t.getId());
        assertThat(opened).allSatisfy(b -> assertThat(b.isUnsealed()).isTrue());
        BidResponse lowest =
                opened.stream()
                        .filter(b -> b.getBidder().getId().equals(contractorA.getId()))
                        .findFirst()
                        .orElseThrow();
        BidResponse other =
                opened.stream()
                        .filter(b -> b.getBidder().getId().equals(contractorB.getId()))
                        .findFirst()
                        .orElseThrow();
        assertThat(lowest.getScorePrice()).isEqualByComparingTo("100.00");
        assertThat(other.getScorePrice()).isEqualByComparingTo("89.42");

        ScoreRequest s = new ScoreRequest();
        s.setExperience(new BigDecimal("70"));
        s.setDuration(new BigDecimal("100"));
        s.setQuality(new BigDecimal("80"));
        BidResponse scoredB = tenders.score(t.getId(), other.getId(), s);
        // 89.42*0.6 + 70*0.2 + 100*0.1 + 80*0.1 = 53.652 + 14 + 10 + 8 = 85.65
        assertThat(scoredB.getScoreTotal()).isEqualByComparingTo("85.65");
        tenders.shortlist(t.getId(), lowest.getId(), true);

        actAs(contractorA);
        assertThatThrownBy(() -> bids.withdraw(t.getId())).isInstanceOf(BusinessException.class);

        actAs(developer);
        TenderResponse awarded = tenders.award(t.getId(), award(lowest.getId()));
        assertThat(awarded.getStatus()).isEqualTo(Tender.Status.AWARDED);
        assertThat(awarded.getAwardedTo()).isEqualTo("Alpha Builders");
        List<BidResponse> after = tenders.bidsOf(t.getId());
        assertThat(after)
                .extracting(BidResponse::getStatus)
                .containsExactlyInAnyOrder(TenderBid.Status.AWARDED, TenderBid.Status.REJECTED);

        actAs(contractorB);
        assertThat(bids.myBids().get(0).getStatus()).isEqualTo(TenderBid.Status.REJECTED);
    }

    private static AwardRequest award(UUID bidId) {
        AwardRequest a = new AwardRequest();
        a.setBidId(bidId);
        a.setReason("Lowest price with the strongest references");
        return a;
    }

    @Test
    void theSchedulerClosesATenderItLoadedOutsideATransaction() {
        actAs(developer);
        TenderResponse t =
                tenders.publish(
                        tenders.create(
                                        tender(
                                                "Scheduler closes this",
                                                LocalDateTime.now().plusDays(14)))
                                .getId());
        entityManager.flush();
        entityManager.clear();
        // As the scheduler has it: loaded, then detached, its history never read.
        Tender detached = tenderRepository.findById(t.getId()).orElseThrow();
        entityManager.detach(detached);
        detached.setOpeningAt(LocalDateTime.now().plusDays(1));

        tenders.closeSubmissions(detached);

        assertThat(tenders.load(t.getId()).getStatus()).isEqualTo(Tender.Status.CLOSED);
    }

    @Test
    void aTenderPastItsDeadlineWithNoBidsCanTakeBidsAgain() {
        actAs(developer);
        TenderResponse t =
                tenders.publish(
                        tenders.create(
                                        tender(
                                                "Nobody bid in time",
                                                LocalDateTime.now().plusDays(5)))
                                .getId());
        // The deadline passes with no bid: it is closed and opened, "under evaluation" with
        // nothing to evaluate.
        tenders.close(t.getId());
        tenders.openBids(tenders.load(t.getId()));
        assertThat(tenders.load(t.getId()).getStatus()).isEqualTo(Tender.Status.UNDER_EVALUATION);

        // A new deadline must leave bidders a day at least.
        assertThatThrownBy(() -> tenders.reopen(t.getId(), LocalDateTime.now().plusHours(2), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("24 hours");

        // A contractor verified since the first round fits only now.
        Organization late =
                organizations.save(
                        org("Late Structures", Organization.OrganizationType.CONTRACTOR, true));
        org.mockito.Mockito.clearInvocations(notifier);
        LocalDateTime deadline = LocalDateTime.now().plusDays(7);
        TenderResponse open = tenders.reopen(t.getId(), deadline, null);
        // Those invited the first time are told it is open again; nobody is told twice.
        org.mockito.Mockito.verify(notifier).tenderReopened(any(), eq(contractorA));
        org.mockito.Mockito.verify(notifier).tenderReopened(any(), eq(contractorB));
        org.mockito.Mockito.verify(notifier, org.mockito.Mockito.never())
                .tenderInvitation(any(), eq(contractorA));
        org.mockito.Mockito.verify(notifier, org.mockito.Mockito.never())
                .tenderReopened(any(), eq(late));
        assertThat(open.getStatus()).isEqualTo(Tender.Status.OPEN);
        assertThat(open.getSubmissionDeadline()).isEqualTo(deadline);
        assertThat(tenders.load(t.getId()).isOpened()).isFalse();

        // It takes bids again, and they are sealed until the new opening.
        actAs(contractorA);
        assertThat(bids.submit(t.getId(), bid("47000000", 290)).getStatus())
                .isEqualTo(TenderBid.Status.SUBMITTED);
        actAs(developer);
        assertThat(tenders.bidsOf(t.getId())).allMatch(b -> b.getTotalAmount() == null);
    }

    @Test
    void aTenderWhoseBidsWereOpenedCannotTakeNewBidsAndOnlyItsOwnerReopens() {
        actAs(developer);
        TenderResponse t =
                tenders.publish(
                        tenders.create(tender("Bids were read", LocalDateTime.now().plusDays(5)))
                                .getId());
        actAs(contractorA);
        bids.submit(t.getId(), bid("48000000", 300));

        // Another company cannot reopen it.
        assertThatThrownBy(() -> tenders.reopen(t.getId(), LocalDateTime.now().plusDays(7), null))
                .isInstanceOf(RuntimeException.class);

        actAs(developer);
        // Still open: nothing to reopen.
        assertThatThrownBy(() -> tenders.reopen(t.getId(), LocalDateTime.now().plusDays(7), null))
                .isInstanceOf(BusinessException.class);
        tenders.close(t.getId());
        tenders.openBids(tenders.load(t.getId()));
        // The price is known to the developer now: letting others bid would not be fair.
        assertThatThrownBy(() -> tenders.reopen(t.getId(), LocalDateTime.now().plusDays(7), null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("opened");
        assertThat(tenders.load(t.getId()).getStatus()).isEqualTo(Tender.Status.UNDER_EVALUATION);
    }

    @Test
    void aVerifiedCompanyOfTheRightKindIsInvitedEvenWithoutAListing() {
        // Verified contractors with nothing listed on the marketplace.
        Organization noListing =
                organizations.save(
                        org("Delta Build", Organization.OrganizationType.CONTRACTOR, true));
        Organization optedOut =
                organizations.saveAndFlush(
                        org("Echo Works", Organization.OrganizationType.CONTRACTOR, true));
        actAs(optedOut);
        PrefsRequest off = new PrefsRequest();
        off.setAutoInvite(false);
        bids.savePrefs(off);
        Organization otherTrade =
                organizations.saveAndFlush(
                        org("Foxtrot Finishing", Organization.OrganizationType.CONTRACTOR, true));
        actAs(otherTrade);
        PrefsRequest only = new PrefsRequest();
        only.setCategoryIds(List.of(categories.loadBySlug("materials-cement").getId()));
        bids.savePrefs(only);

        actAs(developer);
        TenderResponse t =
                tenders.publish(
                        tenders.create(tender("Invites by kind", LocalDateTime.now().plusDays(10)))
                                .getId());

        // Invited: the right kind and verified. Not: unverified, another kind, invitations
        // switched off, or a company that chose other categories.
        assertThat(tenders.invitationsOf(t.getId()))
                .extracting(InvitationResponse::getOrganizationId)
                .containsExactlyInAnyOrder(
                        contractorA.getId(), contractorB.getId(), noListing.getId());
    }

    @Test
    void aCompanyThatComesToFitLaterIsInvitedWhileTheTenderIsOpen() {
        actAs(developer);
        TenderResponse t =
                tenders.publish(
                        tenders.create(tender("Late arrivals", LocalDateTime.now().plusDays(10)))
                                .getId());
        assertThat(tenders.inviteNewlyEligible(t.getId())).isZero();

        Organization late =
                organizations.save(
                        org("Late Structures", Organization.OrganizationType.CONTRACTOR, true));
        // What the scheduler does every few minutes.
        assertThat(tenders.inviteNewlyEligible(t.getId())).isEqualTo(1);
        assertThat(tenders.invitationsOf(t.getId()))
                .extracting(InvitationResponse::getOrganizationId)
                .contains(late.getId());
        // Nobody is invited twice, and a closed tender invites nobody.
        assertThat(tenders.inviteNewlyEligible(t.getId())).isZero();
        tenders.close(t.getId());
        organizations.save(org("Too Late", Organization.OrganizationType.CONTRACTOR, true));
        assertThat(tenders.inviteNewlyEligible(t.getId())).isZero();
    }

    @Test
    void onlyApprovedDevelopersPostAndDatesAreValidated() {
        actAs(contractorA);
        assertThatThrownBy(() -> tenders.create(tender("Nope", LocalDateTime.now().plusDays(5))))
                .isInstanceOf(ForbiddenOperationException.class);
        actAs(developer);
        assertThatThrownBy(
                        () -> tenders.create(tender("Too soon", LocalDateTime.now().plusHours(2))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("24 hours");
        TenderRequest bad = tender("Weights", LocalDateTime.now().plusDays(5));
        bad.setWeightQuality(30);
        assertThatThrownBy(() -> tenders.create(bad))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("100");
        TenderResponse t = tenders.create(tender("Cancel me", LocalDateTime.now().plusDays(5)));
        assertThat(tenders.cancel(t.getId(), "Project postponed").getStatus())
                .isEqualTo(Tender.Status.CANCELLED);
        assertThat(tenders.mine())
                .extracting(TenderResponse::getStatus)
                .contains(Tender.Status.CANCELLED);
    }
}
