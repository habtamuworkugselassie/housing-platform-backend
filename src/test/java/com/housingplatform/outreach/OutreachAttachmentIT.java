package com.housingplatform.outreach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.outreach.domain.OutreachContact;
import com.housingplatform.outreach.dto.OutreachDtos.AttachmentResponse;
import com.housingplatform.outreach.repository.OutreachContactRepository;
import com.housingplatform.outreach.service.OutreachService;
import com.housingplatform.shared.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

/** A PDF uploaded for a contact is listed, named in the preview, and can be removed. */
class OutreachAttachmentIT extends BaseIntegrationTest {

    @Autowired OutreachContactRepository contacts;
    @Autowired OutreachService service;

    private static final byte[] PDF = "%PDF-1.4\n%fake\n".getBytes(StandardCharsets.US_ASCII);

    @Test
    void uploadsListsAndDeletes() throws Exception {
        service.seedTemplatesIfEmpty();
        OutreachContact c =
                contacts.save(
                        OutreachContact.builder()
                                .name("CBE")
                                .sector("Bank")
                                .email("cbe@example.et")
                                .build());

        AttachmentResponse a =
                service.addAttachment(
                        c.getId(),
                        new MockMultipartFile(
                                "file", "Proposal for CBE.pdf", "application/pdf", PDF));
        assertThat(a.getFileName()).isEqualTo("Proposal for CBE.pdf");
        assertThat(a.getSize()).isEqualTo(PDF.length);
        assertThat(service.listAttachments(c.getId())).hasSize(1);
        assertThat(service.preview(c.getId(), 2).getAttachments())
                .containsExactly("Proposal for CBE.pdf");

        assertThatThrownBy(
                        () ->
                                service.addAttachment(
                                        c.getId(),
                                        new MockMultipartFile(
                                                "file",
                                                "notes.txt",
                                                "text/plain",
                                                "hello".getBytes())))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("PDF");

        service.deleteAttachment(c.getId(), a.getId());
        assertThat(service.listAttachments(c.getId())).isEmpty();
    }

    @Test
    void fileNamesAreSanitised() {
        assertThat(OutreachService.safeFileName("..\\dir\\My: Proposal?.PDF"))
                .isEqualTo("My Proposal.PDF");
        assertThat(OutreachService.safeFileName(null)).isEqualTo("attachment.pdf");
        assertThat(OutreachService.safeFileName("plan")).isEqualTo("plan.pdf");
    }
}
