package com.housingplatform.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.moderation.domain.ContentReport;
import com.housingplatform.moderation.dto.ContentReportRequest;
import com.housingplatform.moderation.dto.ContentReportResponse;
import com.housingplatform.moderation.service.ContentReportService;
import com.housingplatform.shared.exception.BusinessException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Anyone can report something that should not be on the platform; an admin sees it, acts, and marks
 * it resolved. (Both app stores require this of an app with reviews and live video.)
 */
class ContentReportIT extends BaseIntegrationTest {

    @Autowired ContentReportService service;

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static ContentReportRequest review(String id) {
        ContentReportRequest r = new ContentReportRequest();
        r.setTargetType(ContentReport.TargetType.REVIEW);
        r.setTargetId(id);
        r.setTargetTitle("Review of Abay Contractors");
        r.setReason(ContentReport.Reason.OFFENSIVE);
        r.setDetails("  Insulting language.  ");
        return r;
    }

    @Test
    void aVisitorsReportReachesTheAdminAndIsResolvedWithANote() {
        long before = service.countOpen();
        String target = "rev-" + UUID.randomUUID();

        service.submit(review(target));

        assertThat(service.countOpen()).isEqualTo(before + 1);
        ContentReportResponse open =
                service
                        .adminList(ContentReport.Status.OPEN, PageRequest.of(0, 50))
                        .getContent()
                        .stream()
                        .filter(x -> x.targetId().equals(target))
                        .findFirst()
                        .orElseThrow();
        assertThat(open.reason()).isEqualTo(ContentReport.Reason.OFFENSIVE);
        assertThat(open.details()).isEqualTo("Insulting language.");
        assertThat(open.reporterUserId()).isNull();

        ContentReportResponse done = service.resolve(open.id(), "Review removed.");
        assertThat(done.status()).isEqualTo(ContentReport.Status.RESOLVED);
        assertThat(done.resolutionNote()).isEqualTo("Review removed.");
        assertThat(done.resolvedAt()).isNotNull();
        assertThat(service.countOpen()).isEqualTo(before);
    }

    @Test
    void theSamePersonReportingTheSameThingTwiceIsOneReport() {
        UUID me = UUID.randomUUID();
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new JwtAuthenticationToken(
                                Jwt.withTokenValue("t")
                                        .header("alg", "none")
                                        .subject(me.toString())
                                        .issuedAt(Instant.now())
                                        .expiresAt(Instant.now().plusSeconds(600))
                                        .build()));
        long before = service.countOpen();
        String target = "rev-" + UUID.randomUUID();

        service.submit(review(target));
        service.submit(review(target));

        assertThat(service.countOpen()).isEqualTo(before + 1);
    }

    @Test
    void somethingElseWithNothingWrittenIsRefusedSoTheAdminIsNeverLeftGuessing() {
        long before = service.countOpen();
        ContentReportRequest nothingSaid = review("rev-" + UUID.randomUUID());
        nothingSaid.setReason(ContentReport.Reason.OTHER);
        nothingSaid.setDetails("   ");

        assertThatThrownBy(() -> service.submit(nothingSaid))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("write what is wrong");
        assertThat(service.countOpen()).isEqualTo(before);

        nothingSaid.setDetails("The phone number belongs to someone else.");
        service.submit(nothingSaid);
        assertThat(service.countOpen()).isEqualTo(before + 1);
    }
}
