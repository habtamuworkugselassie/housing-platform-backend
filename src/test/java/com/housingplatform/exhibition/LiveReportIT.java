package com.housingplatform.exhibition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.exhibition.domain.LiveBroadcast;
import com.housingplatform.exhibition.domain.LiveBroadcast.BroadcastStatus;
import com.housingplatform.exhibition.domain.LiveBroadcast.BroadcasterRole;
import com.housingplatform.exhibition.dto.LiveReportDecision;
import com.housingplatform.exhibition.dto.LiveReportRequest;
import com.housingplatform.exhibition.dto.LiveReportResponse;
import com.housingplatform.exhibition.repository.LiveBroadcastReportRepository;
import com.housingplatform.exhibition.repository.LiveBroadcastRepository;
import com.housingplatform.exhibition.service.LiveBroadcastService;
import com.housingplatform.exhibition.service.LiveReportService;
import com.housingplatform.shared.exception.BusinessException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LiveReportIT extends BaseIntegrationTest {

    @Autowired LiveReportService reports;
    @Autowired LiveBroadcastService live;
    @Autowired LiveBroadcastRepository broadcasts;
    @Autowired LiveBroadcastReportRepository reportRows;

    @BeforeEach
    void clean() {
        reportRows.deleteAll();
    }

    private LiveBroadcast broadcast(BroadcastStatus status, String recordingUrl) {
        LiveBroadcast b = new LiveBroadcast();
        b.setRoom("room-" + UUID.randomUUID());
        b.setTitle("Site tour");
        b.setBroadcasterName("Abebe");
        b.setBroadcasterRole(BroadcasterRole.VISITOR);
        b.setStatus(status);
        b.setRecordingUrl(recordingUrl);
        return broadcasts.save(b);
    }

    @Test
    void aViewerReportsAReplayAndAnAdminTakesItDown() {
        LiveBroadcast b = broadcast(BroadcastStatus.ENDED, "https://example.test/replay.mp4");
        reports.report(b.getId(), new LiveReportRequest("harassment", null), "10.0.0.1");
        reports.report(
                b.getId(), new LiveReportRequest("OTHER", "Shows a stolen sign"), "10.0.0.2");

        List<LiveReportResponse> open = reports.list(true);
        assertThat(open).hasSize(2);
        assertThat(open.get(0).broadcastTitle()).isEqualTo("Site tour");
        assertThat(reports.openCounts(List.of(b.getId()))).containsEntry(b.getId(), 2L);
        assertThat(live.listReplays()).anyMatch(r -> r.id().equals(b.getId()));

        LiveReportResponse closed =
                reports.decide(open.get(0).id(), new LiveReportDecision(true, "Removed"));

        assertThat(closed.status()).isEqualTo("ACTIONED");
        // Taking it down closes every report on it and stops offering the replay.
        assertThat(reports.list(true)).isEmpty();
        assertThat(live.listReplays()).noneMatch(r -> r.id().equals(b.getId()));
        assertThat(reports.list(false)).hasSize(2);
    }

    @Test
    void dismissingLeavesTheBroadcastAlone() {
        LiveBroadcast b = broadcast(BroadcastStatus.ENDED, "https://example.test/ok.mp4");
        reports.report(b.getId(), new LiveReportRequest("INAPPROPRIATE", null), "10.0.0.3");
        UUID id = reports.list(true).get(0).id();

        assertThat(reports.decide(id, new LiveReportDecision(false, null)).status())
                .isEqualTo("DISMISSED");
        assertThat(broadcasts.findById(b.getId()).orElseThrow().getRecordingUrl()).isNotNull();
        assertThatThrownBy(() -> reports.decide(id, new LiveReportDecision(true, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already been closed");
    }

    @Test
    void refusesWhatCannotBeReviewed() {
        LiveBroadcast pending = broadcast(BroadcastStatus.REQUESTED, null);
        LiveBroadcast shown = broadcast(BroadcastStatus.LIVE, null);

        assertThatThrownBy(
                        () ->
                                reports.report(
                                        pending.getId(),
                                        new LiveReportRequest("ILLEGAL", null),
                                        "10.0.0.4"))
                .hasMessageContaining("not being shown");
        assertThatThrownBy(
                        () ->
                                reports.report(
                                        shown.getId(),
                                        new LiveReportRequest("NOT_A_REASON", null),
                                        "10.0.0.4"))
                .hasMessageContaining("Choose one of the reasons");
        assertThatThrownBy(
                        () ->
                                reports.report(
                                        shown.getId(),
                                        new LiveReportRequest("OTHER", "  "),
                                        "10.0.0.4"))
                .hasMessageContaining("Tell us what is wrong");
    }

    @Test
    void oneAddressCannotFloodReports() {
        LiveBroadcast b = broadcast(BroadcastStatus.LIVE, null);
        for (int i = 0; i < 10; i++) {
            reports.report(b.getId(), new LiveReportRequest("SCAM_OR_FRAUD", null), "10.0.0.9");
        }
        assertThatThrownBy(
                        () ->
                                reports.report(
                                        b.getId(),
                                        new LiveReportRequest("SCAM_OR_FRAUD", null),
                                        "10.0.0.9"))
                .hasMessageContaining("several reports already");
    }
}
