package com.housingplatform.construction.service.impl;

import com.housingplatform.construction.domain.BillOfQuantities;
import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.dto.BillOfQuantitiesRequest;
import com.housingplatform.construction.dto.BillOfQuantitiesResponse;
import com.housingplatform.construction.dto.BoQItemRequest;
import com.housingplatform.construction.dto.BoQItemResponse;
import com.housingplatform.construction.repository.BillOfQuantitiesRepository;
import com.housingplatform.construction.service.BillOfQuantitiesMapper;
import com.housingplatform.construction.service.BillOfQuantitiesService;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.repository.ProductOrderItemRepository;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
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
        boq.setTotalEstimatedCost(addItems(boq, request.getItems()));

        BillOfQuantities saved = boqRepository.save(boq);
        return enrich(boqMapper.toResponse(saved));
    }

    /**
     * Builds the lines. A line picked from the catalogue ({@code listingId}) takes its name, unit
     * and price from the listing unless the request overrides them; the price is the listing's
     * VAT-inclusive price per its unit, so BoQ totals are comparable with the marketplace.
     */
    private BigDecimal addItems(BillOfQuantities boq, List<BoQItemRequest> requests) {
        List<BoQItemRequest> items = requests == null ? List.of() : requests;
        Map<UUID, MarketListing> picked =
                listingsFor(items.stream().map(BoQItemRequest::getListingId));
        BigDecimal totalCost = BigDecimal.ZERO;
        for (int i = 0; i < items.size(); i++) {
            BoQItemRequest r = items.get(i);
            BoQItem item = boqMapper.toItemEntity(r);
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
            if (item.getUnitPrice() == null) {
                throw new BusinessException(
                        "Line "
                                + (i + 1)
                                + ": unit price is required (the listing has no fixed price)");
            }
            item.setBillOfQuantities(boq);
            item.setTotalPrice(item.getQuantity().multiply(item.getUnitPrice()));
            item.setSequence(i + 1);
            boq.getItems().add(item);
            totalCost = totalCost.add(item.getTotalPrice());
        }
        return totalCost;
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
        return enrich(boqMapper.toResponse(requireBoQ(id)));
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

        return boqs.stream()
                .map(boqMapper::toResponse)
                .map(this::enrich)
                .collect(Collectors.toList());
    }

    @Override
    public BillOfQuantitiesResponse updateBoQ(UUID id, BillOfQuantitiesRequest request) {
        BillOfQuantities boq = requireBoQ(id);

        // Clear existing items
        boq.getItems().clear();

        // Update basic fields
        boq.setName(request.getName());
        boq.setDescription(request.getDescription());
        bindOwner(boq, request.getProjectId(), request.getPropertyId());

        boq.setTotalEstimatedCost(addItems(boq, request.getItems()));

        BillOfQuantities updated = boqRepository.save(boq);
        return enrich(boqMapper.toResponse(updated));
    }

    @Override
    public void deleteBoQ(UUID id) {
        boqRepository.delete(requireBoQ(id));
    }
}
