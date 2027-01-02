package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionDailyLog;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.dto.DailyLogRequest;
import com.housingplatform.construction.dto.DailyLogResponse;
import com.housingplatform.construction.repository.ConstructionDailyLogRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.construction.service.DailyLogService;
import com.housingplatform.identity.domain.User;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PlatformTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class DailyLogServiceImpl implements DailyLogService {

    private final ConstructionDailyLogRepository logRepository;
    private final ProjectWorkSupport support;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<DailyLogResponse> getLogs(UUID projectId) {
        accessGuard.requireProject(projectId);
        return respond(logRepository.findByProjectIdNewestFirst(projectId));
    }

    @Override
    public DailyLogResponse create(UUID projectId, DailyLogRequest request) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        ConstructionDailyLog log =
                ConstructionDailyLog.builder()
                        .project(project)
                        .authorId(accessGuard.currentUserId())
                        .build();
        apply(log, projectId, request);
        return respond(List.of(logRepository.save(log))).get(0);
    }

    @Override
    public DailyLogResponse update(UUID projectId, UUID logId, DailyLogRequest request) {
        ConstructionDailyLog log = require(projectId, logId);
        apply(log, projectId, request);
        return respond(List.of(logRepository.save(log))).get(0);
    }

    @Override
    public void delete(UUID projectId, UUID logId) {
        logRepository.delete(require(projectId, logId));
    }

    private ConstructionDailyLog require(UUID projectId, UUID logId) {
        accessGuard.requireProject(projectId);
        return logRepository
                .findById(logId)
                .filter(l -> l.getProject().getId().equals(projectId))
                .orElseThrow(() -> new ResourceNotFoundException("Site log entry", logId));
    }

    /** One entry per day, and never for a day still to come. */
    private void apply(ConstructionDailyLog log, UUID projectId, DailyLogRequest r) {
        if (r.getLogDate().isAfter(PlatformTime.today())) {
            throw new BusinessException("A site log is written for today or a day before");
        }
        logRepository
                .findByProjectIdAndLogDate(projectId, r.getLogDate())
                .filter(other -> !other.getId().equals(log.getId()))
                .ifPresent(
                        other -> {
                            throw new BusinessException(
                                    "There is already a site log for this day. Edit that one instead.");
                        });
        log.setLogDate(r.getLogDate());
        log.setWeather(r.getWeather());
        log.setWorkersOnSite(r.getWorkersOnSite());
        log.setWorkDone(r.getWorkDone().trim());
        log.setDelays(r.getDelays());
        log.setIncidents(r.getIncidents());
        log.setVisitors(r.getVisitors());
        log.setNotes(r.getNotes());
    }

    private List<DailyLogResponse> respond(List<ConstructionDailyLog> logs) {
        Map<UUID, User> users =
                support.usersById(logs.stream().map(ConstructionDailyLog::getAuthorId).toList());
        return logs.stream()
                .map(
                        l ->
                                DailyLogResponse.builder()
                                        .id(l.getId())
                                        .projectId(l.getProject().getId())
                                        .logDate(l.getLogDate())
                                        .weather(l.getWeather())
                                        .workersOnSite(l.getWorkersOnSite())
                                        .workDone(l.getWorkDone())
                                        .delays(l.getDelays())
                                        .incidents(l.getIncidents())
                                        .visitors(l.getVisitors())
                                        .notes(l.getNotes())
                                        .authorId(l.getAuthorId())
                                        .authorName(
                                                ProjectTeamServiceImpl.nameOf(
                                                        users.get(l.getAuthorId())))
                                        .build())
                .toList();
    }
}
