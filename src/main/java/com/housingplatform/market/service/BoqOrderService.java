package com.housingplatform.market.service;

import com.housingplatform.construction.domain.BillOfQuantities;
import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.repository.BillOfQuantitiesRepository;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.service.ConstructionAccessGuard;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.dto.MarketOrderDtos.*;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.repository.ProductOrderItemRepository;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orders the materials of a construction project's bill of quantities straight from the suppliers
 * whose listings the lines are linked to: one marketplace order per supplier, tied to the project,
 * the bill and each line so progress shows on the bill.
 */
@Service
@RequiredArgsConstructor
public class BoqOrderService {

    private final BillOfQuantitiesRepository boqs;
    private final ConstructionProjectRepository projects;
    private final ConstructionAccessGuard guard;
    private final MarketListingRepository listings;
    private final ProductOrderItemRepository orderItems;
    private final ProductOrderService orders;

    @Transactional
    public BoqOrderResponse order(BoqOrderRequest r) {
        BillOfQuantities boq =
                boqs.findById(r.getBoqId())
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "BillOfQuantities", r.getBoqId()));
        if (!guard.canAccessBoQ(boq))
            throw new ResourceNotFoundException("BillOfQuantities", r.getBoqId());
        UUID projectId = boq.getProject() != null ? boq.getProject().getId() : boq.getProjectId();
        if (projectId == null)
            throw new BusinessException(
                    "Only a construction project's bill of quantities can be ordered");
        ConstructionProject project =
                projects.findById(projectId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "ConstructionProject", projectId));

        Map<UUID, BoQItem> items =
                boq.getItems().stream()
                        .collect(Collectors.toMap(BoQItem::getId, Function.identity()));
        Set<UUID> seen = new HashSet<>();
        Map<UUID, BigDecimal> already = orderItems.ordered(items.keySet());
        List<ProductOrderService.ProjectLine> lines = new ArrayList<>();
        for (BoqOrderLine line : r.getLines()) {
            BoQItem item = items.get(line.getBoqItemId());
            if (item == null)
                throw new BusinessException("A line does not belong to this bill of quantities");
            if (!seen.add(item.getId()))
                throw new BusinessException("\"" + item.getItemName() + "\" is listed twice");
            if (item.getListingId() == null)
                throw new BusinessException(
                        "\"" + item.getItemName() + "\" is not linked to a supplier's product");
            BigDecimal remaining =
                    item.getQuantity()
                            .subtract(already.getOrDefault(item.getId(), BigDecimal.ZERO));
            if (line.getQuantity().compareTo(remaining) > 0) {
                throw new BusinessException(
                        "Only "
                                + remaining
                                        .stripTrailingZeros()
                                        .toPlainString()
                                        .replaceAll("^$", "0")
                                + " "
                                + item.getUnit()
                                + " of \""
                                + item.getItemName()
                                + "\" is left to order");
            }
            MarketListing l =
                    listings.findById(item.getListingId())
                            .orElseThrow(
                                    () ->
                                            new BusinessException(
                                                    "\""
                                                            + item.getItemName()
                                                            + "\" is no longer in the marketplace"));
            lines.add(new ProductOrderService.ProjectLine(l, line.getQuantity(), item.getId()));
        }

        ProductOrderCreate common = new ProductOrderCreate();
        common.setPaymentMethod(r.getPaymentMethod());
        common.setDeliveryAddress(
                blank(r.getDeliveryAddress()) ? siteAddress(project) : r.getDeliveryAddress());
        common.setDeliveryRegion(
                blank(r.getDeliveryRegion()) ? project.getLocationCity() : r.getDeliveryRegion());
        common.setContactPhone(r.getContactPhone());
        common.setContactEmail(r.getContactEmail());
        common.setNotes(r.getNotes());

        List<ProductOrderResponse> placed =
                orders.placeForProject(projectId, boq.getId(), lines, common);
        BigDecimal total =
                placed.stream()
                        .map(ProductOrderResponse::getTotal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        return BoqOrderResponse.builder().orders(placed).total(total).build();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String siteAddress(ConstructionProject p) {
        List<String> parts = new ArrayList<>();
        for (String s :
                new String[] {p.getLocationAddress(), p.getLocationCity(), p.getLocationState()})
            if (!blank(s)) parts.add(s);
        return String.join(", ", parts);
    }
}
