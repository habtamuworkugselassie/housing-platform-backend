package com.housingplatform.market.service.impl;

import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;
import com.housingplatform.market.domain.TenderInvitation;
import com.housingplatform.market.repository.TenderBidRepository;
import com.housingplatform.market.repository.TenderInvitationRepository;
import com.housingplatform.market.repository.TenderRepository;
import com.housingplatform.market.service.MarketNotifier;
import com.housingplatform.market.service.TenderScheduler;
import com.housingplatform.market.service.TenderService;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** See {@link TenderScheduler}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class TenderSchedulerImpl implements TenderScheduler {

    private final TenderRepository tenders;
    private final TenderBidRepository bids;
    private final TenderInvitationRepository invitations;
    private final TenderService tenderService;
    private final MarketNotifier notifier;

    @Override
    @Scheduled(fixedDelayString = "${app.tenders.tick-ms:600000}", initialDelayString = "90000")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();
        for (Tender t : tenders.findByStatusAndSubmissionDeadlineBefore(Tender.Status.OPEN, now)) {
            try {
                tenderService.closeSubmissions(t);
            } catch (RuntimeException e) {
                log.warn("Could not close tender {}: {}", t.getReference(), e.getMessage());
            }
        }
        for (Tender t : tenders.findByStatusAndOpeningAtBefore(Tender.Status.CLOSED, now)) {
            try {
                tenderService.openBids(t);
            } catch (RuntimeException e) {
                log.warn("Could not open tender {}: {}", t.getReference(), e.getMessage());
            }
        }
        // A company approved, verified or registered after a tender was published is invited to it
        // while it is still open: matching used to happen once, at publish.
        for (Tender t : tenders.findByStatusAndSubmissionDeadlineAfter(Tender.Status.OPEN, now)) {
            try {
                int invited = tenderService.inviteNewlyEligible(t.getId());
                if (invited > 0)
                    log.info("Tender {}: {} more organizations invited", t.getReference(), invited);
            } catch (RuntimeException e) {
                log.warn("Could not match tender {}: {}", t.getReference(), e.getMessage());
            }
        }
        for (Tender t :
                tenders.findByStatusAndReminderSentFalseAndSubmissionDeadlineBetween(
                        Tender.Status.OPEN, now, now.plusHours(48))) {
            try {
                remind(t);
            } catch (RuntimeException e) {
                log.warn(
                        "Could not send reminders for tender {}: {}",
                        t.getReference(),
                        e.getMessage());
            }
        }
    }

    @Override
    public void remind(Tender t) {
        Set<UUID> submitted =
                bids.findByTenderIdOrderBySubmittedAtAsc(t.getId()).stream()
                        .filter(TenderBid::isLive)
                        .map(b -> b.getBidder().getId())
                        .collect(Collectors.toSet());
        for (TenderInvitation i : invitations.findByTenderIdOrderByCreatedAtAsc(t.getId())) {
            if (i.getDeclinedAt() != null || submitted.contains(i.getOrganization().getId()))
                continue;
            notifier.tenderReminder(t, i.getOrganization());
        }
        t.setReminderSent(true);
        tenders.save(t);
    }
}
