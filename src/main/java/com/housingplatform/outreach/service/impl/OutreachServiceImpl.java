package com.housingplatform.outreach.service.impl;

import com.housingplatform.outreach.domain.OutreachAttachment;
import com.housingplatform.outreach.domain.OutreachContact;
import com.housingplatform.outreach.domain.OutreachMessage;
import com.housingplatform.outreach.domain.OutreachTemplate;
import com.housingplatform.outreach.domain.TemplateKey;
import com.housingplatform.outreach.dto.MailOptions;
import com.housingplatform.outreach.dto.MailUpload;
import com.housingplatform.outreach.dto.OutreachDtos.*;
import com.housingplatform.outreach.dto.RenderedTemplate;
import com.housingplatform.outreach.repository.OutreachAttachmentRepository;
import com.housingplatform.outreach.repository.OutreachContactRepository;
import com.housingplatform.outreach.repository.OutreachMessageRepository;
import com.housingplatform.outreach.repository.OutreachTemplateRepository;
import com.housingplatform.outreach.service.OutreachMailer;
import com.housingplatform.outreach.service.OutreachScheduler;
import com.housingplatform.outreach.service.OutreachService;
import com.housingplatform.outreach.service.OutreachSettingsService;
import com.housingplatform.outreach.service.OutreachTemplateRenderer;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.mail.MailLocale;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** See {@link OutreachService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class OutreachServiceImpl implements OutreachService {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /** Statuses an import must never overwrite: the contact told us something. */
    private static final Set<OutreachContact.Status> PROTECTED =
            EnumSet.of(
                    OutreachContact.Status.OPTED_OUT,
                    OutreachContact.Status.REPLIED,
                    OutreachContact.Status.REGISTERED,
                    OutreachContact.Status.BOUNCED);

    private final OutreachContactRepository contacts;
    private final OutreachTemplateRepository templates;
    private final OutreachMessageRepository messages;
    private final OutreachTemplateRenderer renderer;
    private final OutreachMailer mailer;
    private final OutreachSettingsService settings;
    private final OutreachAttachmentRepository attachments;

    private static final int MAX_UPLOADS_PER_CONTACT = 5;
    private static final long MAX_UPLOAD_BYTES = 15L * 1024 * 1024;

    // ------------------------------------------------------------------ import

    /**
     * CSV with the prospect-list header:
     * name,sector,email,phone,website,city,confidence,source_url,notes[,locale,hook,contact_name,owner].
     */
    @Override
    @Transactional
    public ImportResult importCsv(java.io.InputStream in) throws IOException {
        List<Map<String, String>> rows =
                parseCsv(new InputStreamReader(in, StandardCharsets.UTF_8));
        int added = 0, updated = 0, invalid = 0, protectedCount = 0;
        List<String> problems = new ArrayList<>();
        for (Map<String, String> r : rows) {
            String name = r.getOrDefault("name", "").trim();
            String email = r.getOrDefault("email", "").trim().toLowerCase(Locale.ROOT);
            if (name.isEmpty() || !EMAIL.matcher(email).matches()) {
                invalid++;
                if (!name.isEmpty() && problems.size() < 50)
                    problems.add(name + ": no valid email");
                continue;
            }
            Optional<OutreachContact> existing = contacts.findByEmailIgnoreCase(email);
            OutreachContact c =
                    existing.orElseGet(() -> OutreachContact.builder().email(email).build());
            if (existing.isPresent() && PROTECTED.contains(c.getStatus())) {
                protectedCount++;
                continue;
            }
            c.setName(name);
            c.setSector(blankTo(r.get("sector"), "Other"));
            c.setPhone(trimOrNull(r.get("phone")));
            c.setWebsite(trimOrNull(r.get("website")));
            c.setCity(trimOrNull(r.get("city")));
            c.setConfidence(trimOrNull(r.get("confidence")));
            c.setSourceUrl(trimOrNull(r.get("source_url")));
            c.setNotes(trimOrNull(r.get("notes")));
            if (trimOrNull(r.get("locale")) != null)
                c.setLocale(MailLocale.normalize(r.get("locale")));
            if (trimOrNull(r.get("hook")) != null) c.setHook(r.get("hook").trim());
            if (trimOrNull(r.get("contact_name")) != null)
                c.setContactName(r.get("contact_name").trim());
            if (trimOrNull(r.get("owner")) != null) c.setOwner(r.get("owner").trim());
            if (trimOrNull(r.get("template_key")) != null) {
                c.setTemplateKey(r.get("template_key").trim().toUpperCase(Locale.ROOT));
            }
            contacts.save(c);
            if (existing.isPresent()) updated++;
            else added++;
        }
        return ImportResult.builder()
                .added(added)
                .updated(updated)
                .skippedInvalid(invalid)
                .skippedProtected(protectedCount)
                .problems(problems)
                .build();
    }

    // ------------------------------------------------------------------ contacts

    @Override
    @Transactional(readOnly = true)
    public Page<ContactResponse> search(
            OutreachContact.Status status, String sector, String q, Pageable pageable) {
        // Built dynamically: a JPQL "(:q is null or lower(x) like :q)" makes Postgres infer the
        // null parameter as bytea and fail with "function lower(bytea) does not exist".
        Specification<OutreachContact> spec = (root, query, cb) -> cb.conjunction();
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        String sec = blankToNull(sector);
        if (sec != null) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.equal(
                                            cb.lower(root.get("sector")),
                                            sec.toLowerCase(Locale.ROOT)));
        }
        String term = blankToNull(q);
        if (term != null) {
            String like = "%" + term.toLowerCase(Locale.ROOT) + "%";
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("name")), like),
                                            cb.like(cb.lower(root.get("email")), like)));
        }
        Pageable sorted =
                pageable.getSort().isSorted()
                        ? pageable
                        : PageRequest.of(
                                pageable.getPageNumber(),
                                pageable.getPageSize(),
                                Sort.by(Sort.Direction.DESC, "updatedAt"));
        return contacts.findAll(spec, sorted).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public ContactResponse get(UUID id) {
        return toResponse(load(id));
    }

    @Override
    @Transactional
    public ContactResponse update(UUID id, UpdateContactRequest r) {
        OutreachContact c = load(id);
        if (r.getContactName() != null) c.setContactName(trimOrNull(r.getContactName()));
        if (r.getTemplateKey() != null) {
            String k = r.getTemplateKey().trim().toUpperCase(Locale.ROOT);
            if (!k.isEmpty()) TemplateKey.valueOf(k);
            c.setTemplateKey(k.isEmpty() ? null : k);
        }
        if (r.getLocale() != null) c.setLocale(MailLocale.normalize(r.getLocale()));
        if (r.getHook() != null) c.setHook(trimOrNull(r.getHook()));
        if (r.getOwner() != null) c.setOwner(trimOrNull(r.getOwner()));
        if (r.getNotes() != null) c.setNotes(trimOrNull(r.getNotes()));
        if (r.getPhone() != null) c.setPhone(trimOrNull(r.getPhone()));
        if (r.getStatus() != null) setStatus(c, r.getStatus());
        return toResponse(contacts.save(c));
    }

    /** Queues every NEW contact that has not been emailed yet. */
    @Override
    @Transactional
    public int queueAllNew() {
        LocalDateTime now = LocalDateTime.now();
        int n = 0;
        for (OutreachContact c : contacts.findByStatusAndStep(OutreachContact.Status.NEW, 0)) {
            c.setStatus(OutreachContact.Status.QUEUED);
            c.setNextActionAt(now);
            contacts.save(c);
            n++;
        }
        return n;
    }

    /** Queue the first email. Only NEW or PAUSED contacts move; others are left as they are. */
    @Override
    @Transactional
    public int queue(List<UUID> ids) {
        int n = 0;
        LocalDateTime now = LocalDateTime.now();
        for (UUID id : ids) {
            OutreachContact c = load(id);
            if (c.getStatus() == OutreachContact.Status.NEW
                    || c.getStatus() == OutreachContact.Status.PAUSED) {
                if (c.getStep() == 0) {
                    c.setStatus(OutreachContact.Status.QUEUED);
                } else {
                    c.setStatus(OutreachContact.Status.SENT); // resume waiting for the follow-up
                }
                if (c.getNextActionAt() == null || c.getNextActionAt().isBefore(now)) {
                    c.setNextActionAt(now.plusSeconds(n * 30L));
                }
                c.setLastError(null);
                contacts.save(c);
                n++;
            }
        }
        return n;
    }

    @Override
    @Transactional
    public int pause(List<UUID> ids) {
        int n = 0;
        for (UUID id : ids) {
            OutreachContact c = load(id);
            if (c.getStatus() == OutreachContact.Status.QUEUED
                    || c.getStatus() == OutreachContact.Status.SENT) {
                c.setStatus(OutreachContact.Status.PAUSED);
                contacts.save(c);
                n++;
            }
        }
        return n;
    }

    private void setStatus(OutreachContact c, OutreachContact.Status s) {
        c.setStatus(s);
        if (s == OutreachContact.Status.REPLIED && c.getRepliedAt() == null) {
            c.setRepliedAt(LocalDateTime.now());
        }
        if (s == OutreachContact.Status.QUEUED && c.getNextActionAt() == null) {
            c.setNextActionAt(LocalDateTime.now());
        }
    }

    // ------------------------------------------------------------------ preview / messages

    @Override
    @Transactional(readOnly = true)
    public PreviewResponse preview(UUID id, int step) {
        OutreachContact c = load(id);
        RenderedTemplate r = render(c, step);
        boolean first = step != 2;
        MailOptions o = first ? MailOptions.firstEmail() : MailOptions.followUp();
        return PreviewResponse.builder()
                .to(c.getEmail())
                .subject(r.subject())
                .body(r.body())
                .html(
                        mailer.html(
                                r.subject(),
                                r.body(),
                                c.getLocale(),
                                o.includePackages(),
                                renderer.registerUrl(c)))
                .templateKey(
                        (first ? OutreachTemplateRenderer.effectiveKey(c) : TemplateKey.FOLLOW_UP)
                                .name())
                .locale(c.getLocale())
                .attachments(
                        java.util.stream.Stream.concat(
                                        OutreachMailer.attachmentNames(c.getLocale(), o).stream()
                                                .map(OutreachMailer::displayName),
                                        attachments
                                                .findByContactIdOrderByCreatedAtAsc(c.getId())
                                                .stream()
                                                .map(OutreachAttachment::getFileName))
                                .toList())
                .build();
    }

    /** HTML for text the admin edited in the drawer. */
    @Override
    @Transactional(readOnly = true)
    public String renderHtml(UUID id, RenderRequest r) {
        OutreachContact c = load(id);
        return mailer.html(
                r.getSubject() == null ? "" : r.getSubject(),
                r.getBody() == null ? "" : r.getBody(),
                c.getLocale(),
                r.isIncludePackages(),
                renderer.registerUrl(c));
    }

    @Override
    public RenderedTemplate render(OutreachContact c, int step) {
        TemplateKey key =
                step == 2 ? TemplateKey.FOLLOW_UP : OutreachTemplateRenderer.effectiveKey(c);
        String locale = MailLocale.normalize(c.getLocale());
        OutreachTemplate t =
                templates
                        .findByTemplateKeyAndLocale(key.name(), locale)
                        .or(() -> templates.findByTemplateKeyAndLocale(key.name(), MailLocale.EN))
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "No template for " + key + " / " + locale));
        String firstSubject =
                messages.findByContactIdOrderBySentAtAsc(c.getId()).stream()
                        .findFirst()
                        .map(OutreachMessage::getSubject)
                        .orElse(null);
        return renderer.render(t, c, firstSubject);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MessageResponse> messagesFor(UUID id) {
        return messages.findByContactIdOrderBySentAtAsc(id).stream()
                .map(
                        m ->
                                MessageResponse.builder()
                                        .id(m.getId())
                                        .step(m.getStep())
                                        .subject(m.getSubject())
                                        .body(m.getBody())
                                        .sentAt(m.getSentAt())
                                        .build())
                .toList();
    }

    /** Sends the rendered email for a contact to an address of the admin's choosing. */
    @Override
    @Transactional(readOnly = true)
    public void sendTest(UUID id, String to, int step) {
        if (!mailer.configured()) throw new BusinessException("Outgoing mail is not configured");
        if (to == null || !EMAIL.matcher(to.trim()).matches()) {
            throw new BusinessException("A valid test address is required");
        }
        OutreachContact c = load(id);
        RenderedTemplate r = render(c, step);
        try {
            mailer.send(
                    to.trim(),
                    "[TEST] " + r.subject(),
                    r.body(),
                    c.getLocale(),
                    renderer.registerUrl(c),
                    null,
                    step == 2 ? MailOptions.followUp() : MailOptions.firstEmail(),
                    false);
        } catch (Exception e) {
            throw new BusinessException("Test send failed: " + e.getMessage());
        }
    }

    /**
     * Admin-triggered send with the content as edited in the drawer. Ignores the scheduler's window
     * and caps (a person decided), refuses contacts who opted out or bounced, and records the
     * message so the follow-up threads onto it.
     */
    @Override
    @Transactional
    public ContactResponse sendNow(UUID id, SendNowRequest r) {
        if (!mailer.configured()) throw new BusinessException("Outgoing mail is not configured");
        OutreachContact c = load(id);
        if (c.getStatus() == OutreachContact.Status.OPTED_OUT
                || c.getStatus() == OutreachContact.Status.BOUNCED) {
            throw new BusinessException("This contact opted out or bounced; nothing is sent.");
        }
        if (r.getSubject() == null
                || r.getSubject().isBlank()
                || r.getBody() == null
                || r.getBody().isBlank()) {
            throw new BusinessException("Subject and body are required");
        }
        boolean first = c.getStep() == 0;
        String inReplyTo =
                first
                        ? null
                        : messages.findByContactIdOrderBySentAtAsc(c.getId()).stream()
                                .map(OutreachMessage::getProviderMessageId)
                                .filter(Objects::nonNull)
                                .findFirst()
                                .orElse(null);
        List<MailUpload> uploads =
                r.isAttachUploads()
                        ? attachments.findByContactIdOrderByCreatedAtAsc(c.getId()).stream()
                                .map(
                                        a ->
                                                new MailUpload(
                                                        a.getFileName(),
                                                        a.getData(),
                                                        a.getContentType()))
                                .toList()
                        : List.of();
        String messageId;
        try {
            messageId =
                    mailer.send(
                            c.getEmail(),
                            r.getSubject().trim(),
                            r.getBody(),
                            c.getLocale(),
                            renderer.registerUrl(c),
                            inReplyTo,
                            new MailOptions(
                                    r.isIncludePackages(),
                                    r.isAttachBrochure(),
                                    r.isAttachSponsorship(),
                                    r.isAttachAgreement()),
                            true,
                            uploads);
        } catch (Exception e) {
            c.setLastError(e.getMessage() == null ? "send failed" : e.getMessage());
            contacts.save(c);
            throw new BusinessException("Send failed: " + e.getMessage());
        }
        LocalDateTime now = LocalDateTime.now();
        int step = first ? 1 : Math.max(2, c.getStep() + 1);
        messages.save(
                OutreachMessage.builder()
                        .contact(c)
                        .step(step)
                        .subject(r.getSubject().trim())
                        .body(r.getBody())
                        .providerMessageId(messageId)
                        .sentAt(now)
                        .build());
        c.setStep(step);
        c.setLastSentAt(now);
        c.setLastError(null);
        if (first && r.isScheduleFollowUp()) {
            c.setStatus(OutreachContact.Status.SENT);
            c.setNextActionAt(OutreachScheduler.addBusinessDays(now, followUpAfterDays()));
        } else if (c.getStatus() == OutreachContact.Status.NEW
                || c.getStatus() == OutreachContact.Status.QUEUED
                || c.getStatus() == OutreachContact.Status.SENT
                || c.getStatus() == OutreachContact.Status.PAUSED) {
            c.setStatus(OutreachContact.Status.FOLLOWED_UP);
            c.setNextActionAt(null);
        }
        return toResponse(contacts.save(c));
    }

    private int followUpAfterDays() {
        return settings.current().getFollowUpAfterDays();
    }

    // ------------------------------------------------------------------ uploaded attachments

    @Override
    @Transactional(readOnly = true)
    public List<AttachmentResponse> listAttachments(UUID contactId) {
        load(contactId);
        return attachments.findByContactIdOrderByCreatedAtAsc(contactId).stream()
                .map(OutreachServiceImpl::toResponse)
                .toList();
    }

    /** Stores a PDF for the contact; it is attached to every email sent to them from now on. */
    @Override
    @Transactional
    public AttachmentResponse addAttachment(UUID contactId, MultipartFile file) throws IOException {
        OutreachContact c = load(contactId);
        if (file == null || file.isEmpty()) throw new BusinessException("Choose a PDF to upload");
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new BusinessException("Attachments are limited to 15 MB");
        }
        byte[] data = file.getBytes();
        boolean pdf =
                data.length > 4
                        && data[0] == '%'
                        && data[1] == 'P'
                        && data[2] == 'D'
                        && data[3] == 'F';
        if (!pdf) throw new BusinessException("Only PDF files can be attached");
        if (attachments.countByContactId(contactId) >= MAX_UPLOADS_PER_CONTACT) {
            throw new BusinessException(
                    "At most " + MAX_UPLOADS_PER_CONTACT + " files per contact");
        }
        String name = OutreachService.safeFileName(file.getOriginalFilename());
        OutreachAttachment a =
                attachments.save(
                        OutreachAttachment.builder()
                                .contact(c)
                                .fileName(name)
                                .contentType("application/pdf")
                                .size(data.length)
                                .data(data)
                                .build());
        return toResponse(a);
    }

    @Override
    @Transactional
    public void deleteAttachment(UUID contactId, UUID attachmentId) {
        OutreachAttachment a =
                attachments
                        .findByIdAndContactId(attachmentId, contactId)
                        .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));
        attachments.delete(a);
    }

    private static AttachmentResponse toResponse(OutreachAttachment a) {
        return AttachmentResponse.builder()
                .id(a.getId())
                .fileName(a.getFileName())
                .size(a.getSize())
                .createdAt(a.getCreatedAt())
                .build();
    }

    // ------------------------------------------------------------------ templates

    @Override
    @Transactional
    public List<TemplateResponse> listTemplates() {
        seedTemplatesIfEmpty();
        return templates.findAllByOrderByTemplateKeyAscLocaleAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public TemplateResponse updateTemplate(UUID id, TemplateRequest r) {
        OutreachTemplate t =
                templates
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("OutreachTemplate", id));
        if (r.getSubject() == null
                || r.getSubject().isBlank()
                || r.getBody() == null
                || r.getBody().isBlank()) {
            throw new BusinessException("Subject and body are required");
        }
        t.setSubject(r.getSubject().trim());
        t.setBody(r.getBody().trim());
        return toResponse(templates.save(t));
    }

    @Override
    @Transactional
    public void seedTemplatesIfEmpty() {
        if (templates.count() > 0) return;
        try {
            Resource[] files =
                    new PathMatchingResourcePatternResolver()
                            .getResources("classpath:outreach/*.txt");
            for (Resource f : files) {
                String name = Objects.requireNonNull(f.getFilename());
                String[] parts = name.replace(".txt", "").split("\\.");
                String text = new String(f.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                String[] lines = text.split("\n", 2);
                String subject = lines[0].replaceFirst("^Subject:\\s*", "").trim();
                String body = lines.length > 1 ? lines[1].trim() : "";
                templates.save(
                        OutreachTemplate.builder()
                                .templateKey(parts[0])
                                .locale(parts[1])
                                .subject(subject)
                                .body(body)
                                .build());
            }
            log.info("Seeded {} outreach templates", files.length);
        } catch (IOException e) {
            log.error("Could not seed outreach templates: {}", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ helpers

    @Override
    public OutreachContact load(UUID id) {
        return contacts.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("OutreachContact", id));
    }

    @Override
    public ContactResponse toResponse(OutreachContact c) {
        return ContactResponse.builder()
                .id(c.getId())
                .name(c.getName())
                .contactName(c.getContactName())
                .sector(c.getSector())
                .templateKey(c.getTemplateKey())
                .effectiveTemplateKey(OutreachTemplateRenderer.effectiveKey(c).name())
                .email(c.getEmail())
                .phone(c.getPhone())
                .website(c.getWebsite())
                .city(c.getCity())
                .locale(c.getLocale())
                .confidence(c.getConfidence())
                .sourceUrl(c.getSourceUrl())
                .notes(c.getNotes())
                .hook(c.getHook())
                .owner(c.getOwner())
                .status(c.getStatus())
                .step(c.getStep())
                .nextActionAt(c.getNextActionAt())
                .lastSentAt(c.getLastSentAt())
                .repliedAt(c.getRepliedAt())
                .threadId(c.getThreadId())
                .lastError(c.getLastError())
                .createdAt(c.getCreatedAt())
                .updatedAt(c.getUpdatedAt())
                .build();
    }

    private TemplateResponse toResponse(OutreachTemplate t) {
        return TemplateResponse.builder()
                .id(t.getId())
                .templateKey(t.getTemplateKey())
                .locale(t.getLocale())
                .subject(t.getSubject())
                .body(t.getBody())
                .build();
    }

    /** RFC 4180-ish CSV parser: quoted fields, doubled quotes, newlines inside quotes. */
    public static List<Map<String, String>> parseCsv(Reader reader) throws IOException {
        BufferedReader br = new BufferedReader(reader);
        String text = br.lines().reduce((a, b) -> a + "\n" + b).orElse("");
        if (text.startsWith("﻿")) text = text.substring(1);
        List<List<String>> records = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                cur.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                cur.add(field.toString());
                field.setLength(0);
                records.add(cur);
                cur = new ArrayList<>();
            } else {
                field.append(ch);
            }
        }
        if (field.length() > 0 || !cur.isEmpty()) {
            cur.add(field.toString());
            records.add(cur);
        }
        if (records.isEmpty()) return List.of();
        List<String> header =
                records.get(0).stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        List<Map<String, String>> rows = new ArrayList<>();
        for (List<String> rec : records.subList(1, records.size())) {
            if (rec.stream().allMatch(String::isBlank)) continue;
            Map<String, String> m = new HashMap<>();
            for (int i = 0; i < header.size() && i < rec.size(); i++)
                m.put(header.get(i), rec.get(i));
            rows.add(m);
        }
        return rows;
    }

    private static String trimOrNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String blankTo(String s, String d) {
        return s == null || s.isBlank() ? d : s.trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
