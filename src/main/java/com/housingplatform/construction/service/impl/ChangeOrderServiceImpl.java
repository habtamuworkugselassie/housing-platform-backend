package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.ConstructionChangeOrder;
import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.MaterialOrder;
import com.housingplatform.construction.dto.ChangeOrderDecision;
import com.housingplatform.construction.dto.ChangeOrderRequest;
import com.housingplatform.construction.dto.ChangeOrderResponse;
import com.housingplatform.construction.dto.ProjectBudgetSummary;
import com.housingplatform.construction.repository.ConstructionChangeOrderRepository;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.MaterialOrderRepository;
import com.housingplatform.construction.service.ChangeOrderService;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.identity.domain.User;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ChangeOrderServiceImpl implements ChangeOrderService {

    /** Orders that never turn into money spent. */
    private static final Set<MaterialOrder.OrderStatus> NOT_COMMITTED =
            Set.of(
                    MaterialOrder.OrderStatus.DRAFT,
                    MaterialOrder.OrderStatus.CANCELLED,
                    MaterialOrder.OrderStatus.RETURNED);

    private final ConstructionChangeOrderRepository changeOrderRepository;
    private final ConstructionPhaseRepository phaseRepository;
    private final MaterialOrderRepository materialOrderRepository;
    private final ProjectWorkSupport support;
    private final ConstructionAccessGuard accessGuard;

    @Override
    @Transactional(readOnly = true)
    public List<ChangeOrderResponse> getChangeOrders(UUID projectId) {
        accessGuard.requireProject(projectId);
        return respond(changeOrderRepository.findByProjectIdNewestFirst(projectId));
    }

    @Override
    public ChangeOrderResponse create(UUID projectId, ChangeOrderRequest request) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        ConstructionChangeOrder c =
                ConstructionChangeOrder.builder()
                        .project(project)
                        .number(changeOrderRepository.maxNumber(projectId) + 1)
                        .requestedBy(accessGuard.currentUserId())
                        .build();
        apply(c, projectId, request);
        return one(changeOrderRepository.save(c));
    }

    @Override
    public ChangeOrderResponse update(UUID projectId, UUID id, ChangeOrderRequest request) {
        ConstructionChangeOrder c = requireProposed(projectId, id);
        apply(c, projectId, request);
        return one(changeOrderRepository.save(c));
    }

    @Override
    public ChangeOrderResponse decide(UUID projectId, UUID id, ChangeOrderDecision decision) {
        ConstructionChangeOrder c = requireProposed(projectId, id);
        UUID me = accessGuard.currentUserId();
        if (!accessGuard.isAdmin() && me != null && me.equals(c.getRequestedBy())) {
            throw new BusinessException(
                    "Someone other than the person who asked for the change approves or rejects it");
        }
        c.setStatus(
                Boolean.TRUE.equals(decision.approve())
                        ? ConstructionChangeOrder.Status.APPROVED
                        : ConstructionChangeOrder.Status.REJECTED);
        c.setDecidedBy(me);
        c.setDecidedAt(LocalDateTime.now(ZoneOffset.UTC));
        c.setDecisionNote(
                decision.note() == null || decision.note().isBlank()
                        ? null
                        : decision.note().trim());
        return one(changeOrderRepository.save(c));
    }

    @Override
    public ChangeOrderResponse cancel(UUID projectId, UUID id) {
        ConstructionChangeOrder c = requireProposed(projectId, id);
        c.setStatus(ConstructionChangeOrder.Status.CANCELLED);
        return one(changeOrderRepository.save(c));
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectBudgetSummary budget(UUID projectId) {
        ConstructionProject project = accessGuard.requireProject(projectId);
        List<ConstructionChangeOrder> changes =
                changeOrderRepository.findByProjectIdNewestFirst(projectId);
        List<ConstructionChangeOrder> approved =
                changes.stream()
                        .filter(c -> c.getStatus() == ConstructionChangeOrder.Status.APPROVED)
                        .toList();
        BigDecimal approvedCost =
                sum(approved.stream().map(ConstructionChangeOrder::getCostImpact));
        BigDecimal pendingCost =
                sum(
                        changes.stream()
                                .filter(
                                        c ->
                                                c.getStatus()
                                                        == ConstructionChangeOrder.Status.PROPOSED)
                                .map(ConstructionChangeOrder::getCostImpact));
        int approvedDays =
                approved.stream()
                        .mapToInt(c -> c.getTimeImpactDays() == null ? 0 : c.getTimeImpactDays())
                        .sum();

        List<ConstructionPhase> phases =
                phaseRepository.findByProjectIdOrderBySequenceAsc(projectId);
        BigDecimal spent = sum(phases.stream().map(ConstructionPhase::getActualCost));
        BigDecimal committed =
                sum(
                        materialOrderRepository
                                .findByProjectId(projectId, Pageable.unpaged())
                                .stream()
                                .filter(o -> !NOT_COMMITTED.contains(o.getStatus()))
                                .map(MaterialOrder::getTotalAmount));
        BigDecimal original = project.getBudget();
        BigDecimal revised =
                original == null && approved.isEmpty() ? null : nz(original).add(approvedCost);

        List<ProjectBudgetSummary.PhaseBudget> phaseRows =
                phases.stream()
                        .map(
                                p -> {
                                    BigDecimal changesHere =
                                            sum(
                                                    approved.stream()
                                                            .filter(
                                                                    c ->
                                                                            c.getPhase() != null
                                                                                    && c.getPhase()
                                                                                            .getId()
                                                                                            .equals(
                                                                                                    p
                                                                                                            .getId()))
                                                            .map(
                                                                    ConstructionChangeOrder
                                                                            ::getCostImpact));
                                    BigDecimal phaseRevised =
                                            p.getBudget() == null && changesHere.signum() == 0
                                                    ? null
                                                    : nz(p.getBudget()).add(changesHere);
                                    BigDecimal actual = nz(p.getActualCost());
                                    return new ProjectBudgetSummary.PhaseBudget(
                                            p.getId(),
                                            p.getName(),
                                            p.getBudget(),
                                            changesHere,
                                            phaseRevised,
                                            actual,
                                            phaseRevised == null
                                                    ? null
                                                    : phaseRevised.subtract(actual),
                                            phaseRevised != null
                                                    && actual.compareTo(phaseRevised) > 0);
                                })
                        .toList();
        return new ProjectBudgetSummary(
                project.getCurrency() != null ? project.getCurrency().name() : null,
                original,
                approvedCost,
                pendingCost,
                revised,
                spent,
                committed,
                revised == null ? null : revised.subtract(spent),
                revised != null && spent.compareTo(revised) > 0,
                project.getPlannedEndDate(),
                approvedDays,
                project.getPlannedEndDate() == null
                        ? null
                        : project.getPlannedEndDate().plusDays(approvedDays),
                phaseRows);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal sum(Stream<BigDecimal> values) {
        return values.filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private ConstructionChangeOrder requireProposed(UUID projectId, UUID id) {
        accessGuard.requireProject(projectId);
        ConstructionChangeOrder c =
                changeOrderRepository
                        .findById(id)
                        .filter(x -> x.getProject().getId().equals(projectId))
                        .orElseThrow(() -> new ResourceNotFoundException("Change order", id));
        if (c.getStatus() != ConstructionChangeOrder.Status.PROPOSED) {
            throw new BusinessException("This change order has already been decided");
        }
        return c;
    }

    private void apply(ConstructionChangeOrder c, UUID projectId, ChangeOrderRequest r) {
        c.setPhase(support.phaseIn(projectId, r.getPhaseId(), false));
        c.setTitle(r.getTitle().trim());
        c.setDescription(r.getDescription().trim());
        c.setReason(r.getReason());
        c.setCostImpact(r.getCostImpact());
        c.setTimeImpactDays(r.getTimeImpactDays() == null ? 0 : r.getTimeImpactDays());
    }

    private ChangeOrderResponse one(ConstructionChangeOrder c) {
        return respond(List.of(c)).get(0);
    }

    private List<ChangeOrderResponse> respond(List<ConstructionChangeOrder> list) {
        Map<UUID, User> users =
                support.usersById(
                        list.stream()
                                .flatMap(c -> Stream.of(c.getRequestedBy(), c.getDecidedBy()))
                                .toList());
        UUID me = accessGuard.currentUserId();
        boolean admin = accessGuard.isAdmin();
        return list.stream()
                .map(
                        c ->
                                ChangeOrderResponse.builder()
                                        .id(c.getId())
                                        .projectId(c.getProject().getId())
                                        .phaseId(c.getPhase() != null ? c.getPhase().getId() : null)
                                        .phaseName(
                                                c.getPhase() != null
                                                        ? c.getPhase().getName()
                                                        : null)
                                        .number(c.getNumber())
                                        .title(c.getTitle())
                                        .description(c.getDescription())
                                        .reason(c.getReason())
                                        .costImpact(c.getCostImpact())
                                        .timeImpactDays(c.getTimeImpactDays())
                                        .status(c.getStatus())
                                        .requestedBy(c.getRequestedBy())
                                        .requesterName(
                                                ProjectTeamServiceImpl.nameOf(
                                                        users.get(c.getRequestedBy())))
                                        .decidedBy(c.getDecidedBy())
                                        .deciderName(
                                                ProjectTeamServiceImpl.nameOf(
                                                        users.get(c.getDecidedBy())))
                                        .decidedAt(c.getDecidedAt())
                                        .decisionNote(c.getDecisionNote())
                                        .createdAt(c.getCreatedAt())
                                        .canDecide(
                                                c.getStatus()
                                                                == ConstructionChangeOrder.Status
                                                                        .PROPOSED
                                                        && (admin
                                                                || (me != null
                                                                        && !me.equals(
                                                                                c
                                                                                        .getRequestedBy()))))
                                        .build())
                .toList();
    }
}
