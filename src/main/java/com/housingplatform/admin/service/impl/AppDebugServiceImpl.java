package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.domain.AppFailure;
import com.housingplatform.admin.dto.AppDebugDtos.Batch;
import com.housingplatform.admin.dto.AppDebugDtos.Item;
import com.housingplatform.admin.dto.AppDebugDtos.Receipt;
import com.housingplatform.admin.dto.AppDebugDtos.Row;
import com.housingplatform.admin.dto.AppDebugDtos.State;
import com.housingplatform.admin.repository.AppFailureRepository;
import com.housingplatform.admin.service.AppDebugService;
import com.housingplatform.shared.service.DisplaySettingsService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AppDebugServiceImpl implements AppDebugService {

    private final AppFailureRepository failures;
    private final DisplaySettingsService displaySettings;

    /** Reports older than this are removed by themselves. */
    @Value("${app.debug.keep-days:14}")
    private int keepDays;

    /** The address is open to anyone, so the table has a ceiling: past it nothing more is kept. */
    @Value("${app.debug.max-rows:50000}")
    private long maxRows;

    @Override
    @Transactional(readOnly = true)
    public State state() {
        return new State(displaySettings.appDebug(), failures.count());
    }

    @Override
    @Transactional
    public State switchTo(boolean on) {
        displaySettings.setAppDebug(on);
        log.info("App debugging switched {}", on ? "on" : "off");
        return state();
    }

    @Override
    @Transactional
    public Receipt receive(Batch batch) {
        if (!displaySettings.appDebug()) return new Receipt(false, 0);
        List<Item> items = batch.failures() == null ? List.of() : batch.failures();
        if (items.isEmpty() || failures.count() + items.size() > maxRows) {
            return new Receipt(true, 0);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        List<AppFailure> rows =
                items.stream()
                        .filter(item -> item != null)
                        .map(item -> row(batch, item, now))
                        .toList();
        failures.saveAll(rows);
        return new Receipt(true, rows.size());
    }

    private static AppFailure row(Batch batch, Item item, LocalDateTime now) {
        // A phone's clock can be wrong; a time ahead of ours is taken as now.
        LocalDateTime at = item.occurredAt();
        if (at == null || at.isAfter(now)) at = now;
        return AppFailure.builder()
                .occurredAt(at)
                .kind(cut(blankTo(item.kind(), "REQUEST").toUpperCase(Locale.ROOT), 32))
                .method(cut(item.method(), 8))
                .path(cut(item.path(), 512))
                .status(item.status())
                .durationMs(item.durationMs())
                .message(cut(item.message(), 2000))
                .detail(cut(item.detail(), 8000))
                .appVersion(cut(batch.appVersion(), 64))
                .appBuild(cut(batch.appBuild(), 32))
                .platform(cut(batch.platform(), 32))
                .osVersion(cut(batch.osVersion(), 255))
                .language(cut(batch.language(), 16))
                .installId(cut(batch.installId(), 64))
                .build();
    }

    private static String blankTo(String value, String other) {
        return value == null || value.isBlank() ? other : value.trim();
    }

    /** Text from a phone is kept as far as the column goes, never refused for its length. */
    private static String cut(String value, int max) {
        if (value == null) return null;
        String text = value.trim();
        if (text.isEmpty()) return null;
        return text.length() <= max ? text : text.substring(0, max);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Row> failures(String q, String kind, Pageable pageable) {
        String like =
                q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        String only = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase(Locale.ROOT);
        return failures.search(like, only, pageable).map(AppDebugServiceImpl::toRow);
    }

    private static Row toRow(AppFailure f) {
        return new Row(
                f.getId(),
                f.getOccurredAt(),
                f.getCreatedAt(),
                f.getKind(),
                f.getMethod(),
                f.getPath(),
                f.getStatus(),
                f.getDurationMs(),
                f.getMessage(),
                f.getDetail(),
                f.getAppVersion(),
                f.getAppBuild(),
                f.getPlatform(),
                f.getOsVersion(),
                f.getLanguage(),
                f.getInstallId());
    }

    @Override
    @Transactional
    public State clear() {
        int removed = failures.deleteEverything();
        log.info("Removed {} app failure reports", removed);
        return state();
    }

    /** Once a day: reports past their keeping time go. */
    @Scheduled(fixedDelayString = "${app.debug.cleanup-ms:86400000}", initialDelayString = "600000")
    @Transactional
    public void removeOld() {
        int removed =
                failures.deleteOlderThan(LocalDateTime.now(ZoneOffset.UTC).minusDays(keepDays));
        if (removed > 0)
            log.info("Removed {} app failure reports older than {} days", removed, keepDays);
    }
}
