package com.housingplatform.outreach.service;

import com.housingplatform.outreach.domain.OutreachContact;
import com.housingplatform.outreach.dto.OutreachDtos.*;
import com.housingplatform.outreach.dto.RenderedTemplate;
import java.io.IOException;
import java.util.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

public interface OutreachService {

    /**
     * CSV with the prospect-list header:
     * name,sector,email,phone,website,city,confidence,source_url,notes[,locale,hook,contact_name,owner].
     */
    ImportResult importCsv(java.io.InputStream in) throws IOException;

    Page<ContactResponse> search(
            OutreachContact.Status status, String sector, String q, Pageable pageable);

    ContactResponse get(UUID id);

    ContactResponse update(UUID id, UpdateContactRequest r);

    /** Queues every NEW contact that has not been emailed yet. */
    int queueAllNew();

    /** Queue the first email. Only NEW or PAUSED contacts move; others are left as they are. */
    int queue(List<UUID> ids);

    int pause(List<UUID> ids);

    PreviewResponse preview(UUID id, int step);

    /** HTML for text the admin edited in the drawer. */
    String renderHtml(UUID id, RenderRequest r);

    RenderedTemplate render(OutreachContact c, int step);

    List<MessageResponse> messagesFor(UUID id);

    /** Sends the rendered email for a contact to an address of the admin's choosing. */
    void sendTest(UUID id, String to, int step);

    /**
     * Admin-triggered send with the content as edited in the drawer. Ignores the scheduler's window
     * and caps (a person decided), refuses contacts who opted out or bounced, and records the
     * message so the follow-up threads onto it.
     */
    ContactResponse sendNow(UUID id, SendNowRequest r);

    List<AttachmentResponse> listAttachments(UUID contactId);

    /** Stores a PDF for the contact; it is attached to every email sent to them from now on. */
    AttachmentResponse addAttachment(UUID contactId, MultipartFile file) throws IOException;

    void deleteAttachment(UUID contactId, UUID attachmentId);

    List<TemplateResponse> listTemplates();

    TemplateResponse updateTemplate(UUID id, TemplateRequest r);

    void seedTemplatesIfEmpty();

    OutreachContact load(UUID id);

    ContactResponse toResponse(OutreachContact c);

    static String safeFileName(String original) {
        String base = original == null ? "" : original.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).trim();
        base = base.replaceAll("[\\p{Cntrl}\"<>|*?:]", "").trim();
        if (base.isEmpty()) base = "attachment.pdf";
        if (!base.toLowerCase(Locale.ROOT).endsWith(".pdf")) base = base + ".pdf";
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }
}
