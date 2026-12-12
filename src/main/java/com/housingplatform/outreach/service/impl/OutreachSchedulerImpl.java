package com.housingplatform.outreach.service.impl;

import com.housingplatform.exhibition.repository.ExhibitionInterestRepository;
import com.housingplatform.outreach.domain.OutreachContact;
import com.housingplatform.outreach.domain.OutreachContact.Status;
import com.housingplatform.outreach.domain.OutreachMessage;
import com.housingplatform.outreach.domain.OutreachSettings;
import com.housingplatform.outreach.dto.MailOptions;
import com.housingplatform.outreach.dto.MailReply;
import com.housingplatform.outreach.dto.OutreachDtos.Stats;
import com.housingplatform.outreach.dto.RenderedTemplate;
import com.housingplatform.outreach.repository.OutreachContactRepository;
import com.housingplatform.outreach.repository.OutreachMessageRepository;
import com.housingplatform.outreach.service.OutreachMailer;
import com.housingplatform.outreach.service.OutreachProperties;
import com.housingplatform.outreach.service.OutreachReplyReader;
import com.housingplatform.outreach.service.OutreachScheduler;
import com.housingplatform.outreach.service.OutreachService;
import com.housingplatform.outreach.service.OutreachSettingsService;
import com.housingplatform.outreach.service.OutreachTemplateRenderer;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** See {@link OutreachScheduler}. */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutreachSchedulerImpl implements OutreachScheduler {

    static final Pattern OPT_OUT =
            Pattern.compile(
                    "no thanks|not interested|unsubscribe|remove (me|us)|stop (emailing|contacting)|do not (contact|email)|አልፈልግም|አያስፈልግ",
                    Pattern.CASE_INSENSITIVE);

    private static final Set<String> FREE_MAIL =
            Set.of(
                    "gmail.com",
                    "yahoo.com",
                    "hotmail.com",
                    "outlook.com",
                    "icloud.com",
                    "ethionet.et");

    private final OutreachProperties props;
    private final OutreachSettingsService settings;
    private final OutreachContactRepository contacts;
    private final OutreachMessageRepository messages;
    private final OutreachService service;
    private final OutreachMailer mailer;
    private final OutreachTemplateRenderer renderer;
    private final OutreachReplyReader replies;
    private final ExhibitionInterestRepository interests;

    // ------------------------------------------------------------------ sending

    @Override
    @Scheduled(fixedDelayString = "${app.outreach.tick-ms:300000}", initialDelayString = "60000")
    public void tick() {
        OutreachSettings cfg = settings.current();
        if (!cfg.isEnabled() || !mailer.configured()) return;
        if (!insideSendWindow(cfg)) return;
        int room = Math.min(capRemainingToday(cfg), capRemainingThisHour(cfg));
        if (room <= 0) return;
        int batch = Math.min(room, 2);
        if (cfg.isAutoQueueNew()) promoteNew(batch);
        List<OutreachContact> due =
                contacts.findTop20ByStatusInAndNextActionAtLessThanEqualOrderByNextActionAtAsc(
                        List.of(Status.QUEUED, Status.SENT), LocalDateTime.now());
        int sent = 0;
        for (OutreachContact c : due) {
            if (sent >= batch) break;
            try {
                if (c.getStatus() == Status.SENT && c.getStep() >= 1) {
                    syncOne(c);
                    if (c.getStatus() != Status.SENT) continue;
                }
                sendStep(c, c.getStep() == 0 ? 1 : 2);
                sent++;
            } catch (Exception e) {
                log.error("Outreach send to {} failed: {}", c.getEmail(), e.getMessage());
                c.setLastError(truncate(e.getMessage()));
                c.setNextActionAt(LocalDateTime.now().plusHours(6));
                contacts.save(c);
            }
        }
    }

    /** Moves up to {@code n} NEW contacts into the queue so the tick can send them. */
    @Override
    public void promoteNew(int n) {
        LocalDateTime now = LocalDateTime.now();
        List<OutreachContact> fresh =
                contacts.findTop20ByStatusAndStepOrderByCreatedAtAsc(Status.NEW, 0);
        int moved = 0;
        for (OutreachContact c : fresh) {
            if (moved >= n) break;
            c.setStatus(Status.QUEUED);
            c.setNextActionAt(now);
            contacts.save(c);
            moved++;
        }
    }

    @Override
    @Transactional
    public void sendStep(OutreachContact c, int step) throws Exception {
        RenderedTemplate r = service.render(c, step);
        String inReplyTo =
                step == 2
                        ? messages.findByContactIdOrderBySentAtAsc(c.getId()).stream()
                                .map(OutreachMessage::getProviderMessageId)
                                .filter(Objects::nonNull)
                                .findFirst()
                                .orElse(null)
                        : null;
        String messageId =
                mailer.send(
                        c.getEmail(),
                        r.subject(),
                        r.body(),
                        c.getLocale(),
                        renderer.registerUrl(c),
                        inReplyTo,
                        step == 1 ? MailOptions.firstEmail() : MailOptions.followUp());
        LocalDateTime now = LocalDateTime.now();
        messages.save(
                OutreachMessage.builder()
                        .contact(c)
                        .step(step)
                        .subject(r.subject())
                        .body(r.body())
                        .providerMessageId(messageId)
                        .sentAt(now)
                        .build());
        c.setStep(step);
        c.setLastSentAt(now);
        c.setLastError(null);
        if (step == 1) {
            c.setStatus(Status.SENT);
            c.setNextActionAt(
                    OutreachScheduler.addBusinessDays(
                            now, settings.current().getFollowUpAfterDays()));
        } else {
            c.setStatus(Status.FOLLOWED_UP);
            c.setNextActionAt(null);
        }
        contacts.save(c);
        log.info("Outreach step {} sent to {} ({})", step, c.getEmail(), c.getName());
    }

    // ------------------------------------------------------------------ replies

    @Override
    @Scheduled(fixedDelayString = "${app.outreach.sync-ms:1800000}", initialDelayString = "120000")
    public void syncReplies() {
        if (replies.configured()) {
            List<OutreachContact> open =
                    contacts.findByStatusInAndLastSentAtIsNotNull(
                            List.of(Status.SENT, Status.FOLLOWED_UP));
            for (OutreachContact c : open) {
                try {
                    syncOne(c);
                } catch (Exception e) {
                    log.warn("Reply check for {} failed: {}", c.getEmail(), e.getMessage());
                }
            }
        }
        markRegistered();
    }

    /** Any message from the contact since our last email counts as a reply, or an opt-out. */
    @Override
    @Transactional
    public void syncOne(OutreachContact c) throws Exception {
        if (!replies.configured() || c.getLastSentAt() == null) return;
        applyReplies(c, replies.repliesFrom(c.getEmail(), c.getLastSentAt()));
    }

    @Override
    public void applyReplies(OutreachContact c, List<MailReply> found) {
        for (MailReply r : found) {
            c.setStatus(OPT_OUT.matcher(r.text()).find() ? Status.OPTED_OUT : Status.REPLIED);
            c.setRepliedAt(r.receivedAt());
            c.setNextActionAt(null);
            contacts.save(c);
            log.info("Outreach contact {} -> {}", c.getEmail(), c.getStatus());
            return;
        }
    }

    /** A contact whose email (or company domain) registered interest on the portal is done. */
    @Override
    @Transactional
    public void markRegistered() {
        List<OutreachContact> open =
                contacts.findByStatusInAndLastSentAtIsNotNull(
                        List.of(Status.SENT, Status.FOLLOWED_UP, Status.REPLIED));
        if (open.isEmpty()) return;
        Set<String> registeredEmails = new HashSet<>();
        Set<String> registeredDomains = new HashSet<>();
        interests
                .findAll()
                .forEach(
                        i -> {
                            String e =
                                    i.getEmail() == null
                                            ? ""
                                            : i.getEmail().toLowerCase(Locale.ROOT);
                            registeredEmails.add(e);
                            String d = domainOf(e);
                            if (d != null && !FREE_MAIL.contains(d)) registeredDomains.add(d);
                        });
        for (OutreachContact c : open) {
            String e = c.getEmail().toLowerCase(Locale.ROOT);
            String d = domainOf(e);
            if (registeredEmails.contains(e) || (d != null && registeredDomains.contains(d))) {
                c.setStatus(Status.REGISTERED);
                c.setNextActionAt(null);
                contacts.save(c);
                log.info("Outreach contact {} registered on the portal", c.getEmail());
            }
        }
    }

    // ------------------------------------------------------------------ stats / helpers

    @Override
    public Stats stats() {
        OutreachSettings cfg = settings.current();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (Status s : Status.values()) byStatus.put(s.name(), 0L);
        for (Object[] row : contacts.countsByStatus())
            byStatus.put(((Status) row[0]).name(), (Long) row[1]);
        return Stats.builder()
                .byStatus(byStatus)
                .sentToday(sentToday())
                .sentLastHour(
                        messages.countBySentAtGreaterThanEqual(LocalDateTime.now().minusHours(1)))
                .dailyCap(cfg.getDailyCap())
                .hourlyCap(cfg.getHourlyCap())
                .enabled(cfg.isEnabled())
                .autoQueueNew(cfg.isAutoQueueNew())
                .mailConfigured(mailer.configured())
                .replyReaderConfigured(replies.configured())
                .insideSendWindow(insideSendWindow(cfg))
                .senderEmail(mailer.from())
                .replyTo(mailer.replyTo())
                .timezone(props.getTimezone())
                .sendWindowStart(cfg.getSendWindowStart())
                .sendWindowEnd(cfg.getSendWindowEnd())
                .followUpAfterDays(cfg.getFollowUpAfterDays())
                .build();
    }

    @Override
    public boolean insideSendWindow(OutreachSettings cfg) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(props.getTimezone()));
        DayOfWeek d = now.getDayOfWeek();
        if (d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY) return false;
        int h = now.getHour();
        return h >= cfg.getSendWindowStart() && h < cfg.getSendWindowEnd();
    }

    private long sentToday() {
        ZoneId zone = ZoneId.of(props.getTimezone());
        ZonedDateTime startOfDay = ZonedDateTime.now(zone).toLocalDate().atStartOfDay(zone);
        return messages.countBySentAtGreaterThanEqual(
                startOfDay.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime());
    }

    private int capRemainingToday(OutreachSettings cfg) {
        return (int) Math.max(0, cfg.getDailyCap() - sentToday());
    }

    private int capRemainingThisHour(OutreachSettings cfg) {
        return (int)
                Math.max(
                        0,
                        cfg.getHourlyCap()
                                - messages.countBySentAtGreaterThanEqual(
                                        LocalDateTime.now().minusHours(1)));
    }

    static String domainOf(String email) {
        int at = email.indexOf('@');
        return at < 0 ? null : email.substring(at + 1);
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() > 900 ? s.substring(0, 900) : s;
    }
}
