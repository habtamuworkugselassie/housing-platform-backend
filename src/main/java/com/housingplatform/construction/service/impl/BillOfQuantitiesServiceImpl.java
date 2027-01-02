package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.BillOfQuantities;
import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.domain.BoqRateComponent;
import com.housingplatform.construction.domain.ConstructionPhase;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.dto.BillOfQuantitiesRequest;
import com.housingplatform.construction.dto.BillOfQuantitiesResponse;
import com.housingplatform.construction.dto.BoQItemRequest;
import com.housingplatform.construction.dto.BoQItemResponse;
import com.housingplatform.construction.dto.BoqRateComponentRequest;
import com.housingplatform.construction.repository.BillOfQuantitiesRepository;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.service.BillOfQuantitiesMapper;
import com.housingplatform.construction.service.BillOfQuantitiesService;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.repository.ProductOrderItemRepository;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class BillOfQuantitiesServiceImpl implements BillOfQuantitiesService {

    private final BillOfQuantitiesRepository boqRepository;
    private final BillOfQuantitiesMapper boqMapper;
    private final ConstructionAccessGuard accessGuard;
    private final MarketListingRepository listings;
    private final ProductOrderItemRepository orderItems;
    private final ConstructionPhaseRepository phases;

    /** Loads a BoQ the caller may access (see {@link ConstructionAccessGuard#canAccessBoQ}). */
    private BillOfQuantities requireBoQ(UUID id) {
        return boqRepository
                .findById(id)
                .filter(accessGuard::canAccessBoQ)
                .orElseThrow(() -> new ResourceNotFoundException("BillOfQuantities", id));
    }

    /**
     * Validates the project/property a BoQ is being attached to and binds the project association.
     * {@code projectId} on the entity is a read-only mirror of the {@code project} join column, so
     * the association must be set for the link to be persisted at all.
     */
    private void bindOwner(BillOfQuantities boq, UUID projectId, UUID propertyId) {
        ConstructionProject project =
                projectId != null ? accessGuard.requireProject(projectId) : null;
        boq.setProject(project);
        boq.setProjectId(projectId);
        if (propertyId != null
                && !propertyId.equals(boq.getId() == null ? null : boq.getPropertyId())
                && !accessGuard.canAccessProperty(propertyId)) {
            throw new ResourceNotFoundException("Property", propertyId);
        }
        boq.setPropertyId(propertyId);
        // A BoQ with neither a project nor a property has no owner to scope it by; only admins may
        // create such free-standing BoQs.
        if (projectId == null && propertyId == null && !accessGuard.isAdmin()) {
            throw new BusinessException(
                    "A bill of quantities must reference a project or a property");
        }
    }

    @Override
    public BillOfQuantitiesResponse createBoQ(BillOfQuantitiesRequest request) {
        BillOfQuantities boq = boqMapper.toEntity(request);
        bindOwner(boq, request.getProjectId(), request.getPropertyId());
        boq.setStatus(BillOfQuantities.BoQStatus.DRAFT);
        writeFigures(boq, request);
        return view(boqRepository.save(boq));
    }

    /**
     * Builds the lines. A line picked from the catalogue ({@code listingId}) takes its name, unit
     * and price from the listing unless the request overrides them; the price is the listing's
     * VAT-inclusive price per its unit, so BoQ totals are comparable with the marketplace.
     */
    private void addItems(BillOfQuantities boq, List<BoQItemRequest> requests) {
        List<BoQItemRequest> items = requests == null ? List.of() : requests;
        Map<UUID, MarketListing> picked =
                listingsFor(items.stream().map(BoQItemRequest::getListingId));
        Set<UUID> projectPhases = phaseIdsOf(boq, items);
        for (int i = 0; i < items.size(); i++) {
            BoQItemRequest r = items.get(i);
            BoQItem item = boqMapper.toItemEntity(r);
            if (item.getKind() == null) item.setKind(BoQItem.Kind.MEASURED);
            if (item.getPhaseId() != null && !projectPhases.contains(item.getPhaseId()))
                throw new BusinessException(
                        "Line " + (i + 1) + ": the phase is not in this project");
            checkPercent(item.getWastagePercent(), "Line " + (i + 1) + ": wastage");
            item.setSection(trimToNull(item.getSection()));
            item.setItemNumber(trimToNull(item.getItemNumber()));
            addComponents(item, r.getComponents(), i + 1);
            MarketListing l = r.getListingId() == null ? null : picked.get(r.getListingId());
            if (r.getListingId() != null && l == null) {
                throw new BusinessException(
                        "Listing " + r.getListingId() + " is not in the marketplace");
            }
            if (l != null) {
                if (isBlank(item.getItemName())) item.setItemName(l.getTitle());
                if (isBlank(item.getUnit()))
                    item.setUnit(l.getUnit() != null ? l.getUnit() : l.getCategory().getBaseUnit());
                if (item.getUnitPrice() == null)
                    item.setUnitPrice(MarketListingService.normalisedPrice(l));
                if (item.getCategoryId() == null) item.setCategoryId(l.getCategory().getId());
                if (item.getMaterialId() == null) item.setMaterialId(l.getMaterialId());
            }
            if (isBlank(item.getItemName()))
                throw new BusinessException("Line " + (i + 1) + ": item name is required");
            if (isBlank(item.getUnit()))
                throw new BusinessException("Line " + (i + 1) + ": unit is required");
            if (item.getQuantity() == null || item.getQuantity().signum() <= 0)
                throw new BusinessException("Line " + (i + 1) + ": quantity must be positive");
            if (!item.getComponents().isEmpty())
                item.setUnitPrice(BoqCosts.unitPrice(item.getComponents()));
            if (item.getUnitPrice() == null) {
                throw new BusinessException(
                        "Line "
                                + (i + 1)
                                + ": unit price is required (the listing has no fixed price)");
            }
            item.setBillOfQuantities(boq);
            item.setTotalPrice(BoqCosts.money(item.getQuantity().multiply(item.getUnitPrice())));
            item.setSequence(i + 1);
            boq.getItems().add(item);
        }
        numberLines(boq.getItems());
    }

    /** Lines, percentages and the total: what a draft is made of. Whoever writes it prepared it. */
    private void writeFigures(BillOfQuantities boq, BillOfQuantitiesRequest request) {
        checkPercent(request.getOverheadPercent(), "Overhead");
        checkPercent(request.getProfitPercent(), "Profit");
        checkPercent(request.getContingencyPercent(), "Contingency");
        boq.setOverheadPercent(request.getOverheadPercent());
        boq.setProfitPercent(request.getProfitPercent());
        boq.setContingencyPercent(request.getContingencyPercent());
        addItems(boq, request.getItems());
        boq.setTotalEstimatedCost(BoqCosts.summary(boq, Map.of()).total());
        boq.setPreparedBy(UserContext.getCurrentUserIdOrNull());
    }

    private Set<UUID> phaseIdsOf(BillOfQuantities boq, List<BoQItemRequest> items) {
        if (items.stream().noneMatch(r -> r.getPhaseId() != null)) return Set.of();
        if (boq.getProject() == null)
            throw new BusinessException("Only a project's bill of quantities has phases");
        return phases.findByProjectIdOrderBySequenceAsc(boq.getProject().getId()).stream()
                .map(ConstructionPhase::getId)
                .collect(Collectors.toSet());
    }

    private static void addComponents(BoQItem item, List<BoqRateComponentRequest> parts, int line) {
        if (parts == null) return;
        for (int j = 0; j < parts.size(); j++) {
            BoqRateComponentRequest c = parts.get(j);
            String where = "Line " + line + ", cost part " + (j + 1);
            if (c.getKind() == null) throw new BusinessException(where + ": choose what it is");
            if (isBlank(c.getDescription()))
                throw new BusinessException(where + ": a description is required");
            if (c.getQuantityPerUnit() == null || c.getQuantityPerUnit().signum() <= 0)
                throw new BusinessException(where + ": the quantity per unit must be positive");
            if (c.getRate() == null || c.getRate().signum() < 0)
                throw new BusinessException(where + ": the rate cannot be negative");
            item.getComponents()
                    .add(
                            BoqRateComponent.builder()
                                    .item(item)
                                    .kind(c.getKind())
                                    .description(c.getDescription().trim())
                                    .quantityPerUnit(c.getQuantityPerUnit())
                                    .unit(trimToNull(c.getUnit()))
                                    .rate(c.getRate())
                                    .listingId(c.getListingId())
                                    .sequence(j + 1)
                                    .build());
        }
    }

    /**
     * Gives a blank item number its place: "2.03" is the third line of the second section, in the
     * order the sections first appear; a line with no section takes its line number.
     */
    private static void numberLines(List<BoQItem> items) {
        Map<String, Integer> sectionNo = new LinkedHashMap<>();
        Map<String, Integer> inSection = new java.util.HashMap<>();
        for (BoQItem item : items) {
            String s = item.getSection();
            if (s == null) {
                if (item.getItemNumber() == null)
                    item.setItemNumber(String.valueOf(item.getSequence()));
                continue;
            }
            int no = sectionNo.computeIfAbsent(s, k -> sectionNo.size() + 1);
            int n = inSection.merge(s, 1, Integer::sum);
            if (item.getItemNumber() == null)
                item.setItemNumber(no + "." + String.format("%02d", n));
        }
    }

    private static void checkPercent(BigDecimal p, String what) {
        if (p != null && (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0))
            throw new BusinessException(what + " must be between 0 and 100 percent");
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /**
     * The bill as the screens read it: catalogue view, summary, phase names, whether one may
     * approve.
     */
    private BillOfQuantitiesResponse view(BillOfQuantities boq) {
        Set<UUID> ids =
                boq.getItems().stream()
                        .map(BoQItem::getPhaseId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<UUID, String> names =
                ids.isEmpty()
                        ? Map.of()
                        : phases.findAllById(ids).stream()
                                .collect(
                                        Collectors.toMap(
                                                ConstructionPhase::getId,
                                                ConstructionPhase::getName));
        BillOfQuantitiesResponse resp = enrich(boqMapper.toResponse(boq));
        resp.setSummary(BoqCosts.summary(boq, names));
        resp.setCanApprove(canApprove(boq));
        if (resp.getItems() != null)
            resp.getItems()
                    .forEach(
                            i ->
                                    i.setPhaseName(
                                            i.getPhaseId() == null
                                                    ? null
                                                    : names.get(i.getPhaseId())));
        return resp;
    }

    /** Four eyes: whoever prepared the bill as it stands does not approve it; an admin may. */
    private static boolean canApprove(BillOfQuantities boq) {
        if (boq.getStatus() != BillOfQuantities.BoQStatus.DRAFT) return false;
        if (UserContext.isAdmin()) return true;
        UUID me = UserContext.getCurrentUserIdOrNull();
        return me != null && !me.equals(boq.getPreparedBy());
    }

    private static void requireDraft(BillOfQuantities boq) {
        if (boq.getStatus() != BillOfQuantities.BoQStatus.DRAFT)
            throw new BusinessException(
                    "This bill of quantities is approved and can no longer be changed or deleted");
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }

    private Map<UUID, MarketListing> listingsFor(java.util.stream.Stream<UUID> ids) {
        List<UUID> wanted = ids.filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) return Map.of();
        return listings.findAllById(wanted).stream()
                .collect(Collectors.toMap(MarketListing::getId, Function.identity()));
    }

    /**
     * Adds today's catalogue view of each linked line: title, seller, current price, availability.
     */
    private BillOfQuantitiesResponse enrich(BillOfQuantitiesResponse resp) {
        if (resp == null || resp.getItems() == null || resp.getItems().isEmpty()) return resp;
        Map<UUID, MarketListing> byId =
                listingsFor(resp.getItems().stream().map(BoQItemResponse::getListingId));
        List<UUID> ids =
                resp.getItems().stream()
                        .map(BoQItemResponse::getId)
                        .filter(Objects::nonNull)
                        .toList();
        Map<UUID, BigDecimal> ordered = orderItems.ordered(ids);
        Map<UUID, BigDecimal> delivered = orderItems.delivered(ids);
        for (BoQItemResponse item : resp.getItems()) {
            item.setOrderedQuantity(ordered.getOrDefault(item.getId(), BigDecimal.ZERO));
            item.setDeliveredQuantity(delivered.getOrDefault(item.getId(), BigDecimal.ZERO));
            if (item.getListingId() == null) continue;
            MarketListing l = byId.get(item.getListingId());
            if (l == null) {
                item.setListingAvailable(false);
                continue;
            }
            item.setListingTitle(l.getTitle());
            item.setListingSlug(l.getSlug());
            item.setSellerName(l.getOrganization().getName());
            item.setCategoryName(l.getCategory().getNameEn());
            item.setCurrentUnitPrice(MarketListingService.normalisedPrice(l));
            item.setListingAvailable(l.isPublic());
        }
        return resp;
    }

    @Override
    @Transactional(readOnly = true)
    public BillOfQuantitiesResponse getBoQById(UUID id) {
        return view(requireBoQ(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillOfQuantitiesResponse> getAllBoQs(UUID propertyId, UUID projectId) {
        List<BillOfQuantities> boqs;

        if (propertyId != null) {
            boqs =
                    boqRepository.findByPropertyId(propertyId).stream()
                            .filter(accessGuard::canAccessBoQ)
                            .collect(Collectors.toList());
        } else if (projectId != null) {
            accessGuard.requireProject(projectId);
            boqs = boqRepository.findByProjectId(projectId);
        } else if (accessGuard.isAdmin()) {
            boqs = boqRepository.findAll();
        } else {
            // Unfiltered list for non-admins: BoQs of projects and properties the caller can
            // access.
            Map<UUID, BillOfQuantities> visible = new LinkedHashMap<>();
            Set<UUID> projectIds = accessGuard.accessibleProjectIds();
            if (!projectIds.isEmpty()) {
                boqRepository.findByProjectIdIn(projectIds).forEach(b -> visible.put(b.getId(), b));
            }
            Set<UUID> propertyIds = accessGuard.accessiblePropertyIds();
            if (!propertyIds.isEmpty()) {
                boqRepository
                        .findByPropertyIdIn(propertyIds)
                        .forEach(b -> visible.put(b.getId(), b));
            }
            boqs = new ArrayList<>(visible.values());
        }

        return boqs.stream().map(this::view).collect(Collectors.toList());
    }

    @Override
    public BillOfQuantitiesResponse updateBoQ(UUID id, BillOfQuantitiesRequest request) {
        BillOfQuantities boq = requireBoQ(id);
        requireDraft(boq);
        boq.getItems().clear();
        boq.setName(request.getName());
        boq.setDescription(request.getDescription());
        bindOwner(boq, request.getProjectId(), request.getPropertyId());
        writeFigures(boq, request);
        return view(boqRepository.save(boq));
    }

    @Override
    public void deleteBoQ(UUID id) {
        BillOfQuantities boq = requireBoQ(id);
        requireDraft(boq);
        boqRepository.delete(boq);
    }

    @Override
    public BillOfQuantitiesResponse approve(UUID id) {
        BillOfQuantities boq = requireBoQ(id);
        requireDraft(boq);
        if (!canApprove(boq))
            throw new BusinessException(
                    "Someone other than who prepared this bill of quantities must approve it");
        boq.setStatus(BillOfQuantities.BoQStatus.APPROVED);
        boq.setApprovedBy(UserContext.getCurrentUserIdOrNull());
        boq.setApprovedAt(java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
        boqRepository.save(boq);
        if (boq.getProject() != null) budgetPhases(boq.getProject().getId());
        return view(boq);
    }

    /**
     * The approved bills set the budget of every phase they price: its lines with overhead, profit
     * and contingency. A phase no approved line names keeps the budget typed for it.
     */
    private void budgetPhases(UUID projectId) {
        Map<UUID, BigDecimal> budgets = new java.util.HashMap<>();
        for (BillOfQuantities b : boqRepository.findByProjectId(projectId)) {
            if (b.getStatus() != BillOfQuantities.BoQStatus.APPROVED) continue;
            BigDecimal markup = BoqCosts.markup(b);
            for (BoQItem i : b.getItems()) {
                if (i.getPhaseId() == null) continue;
                budgets.merge(i.getPhaseId(), i.getTotalPrice().multiply(markup), BigDecimal::add);
            }
        }
        for (ConstructionPhase p : phases.findAllById(budgets.keySet())) {
            p.setBudget(BoqCosts.money(budgets.get(p.getId())));
            phases.save(p);
        }
    }
}
