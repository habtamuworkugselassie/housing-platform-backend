package com.housingplatform.market.service;

import com.housingplatform.construction.domain.Material;
import com.housingplatform.construction.domain.MaterialInventory;
import com.housingplatform.construction.repository.MaterialInventoryRepository;
import com.housingplatform.construction.repository.MaterialRepository;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.ProductOrderItem;
import com.housingplatform.market.repository.ProductOrderRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps a construction project's material inventory in step with its supplier orders: once an order
 * is delivered, each item is added to the project's stock (one row per material), and the order is
 * marked so it is counted only once. Also catches up delivered orders at startup.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SiteStockService implements ApplicationRunner {

    private final MaterialRepository materials;
    private final MaterialInventoryRepository inventory;
    private final ProductOrderRepository orders;

    /** Adds the items of a delivered project order to the project's inventory, once. */
    @Transactional
    public void receive(ProductOrder o) {
        if (o.getProjectId() == null || o.getSiteStockedAt() != null) return;
        for (ProductOrderItem i : o.getItems()) {
            Material m = materialFor(o, i);
            MaterialInventory row =
                    inventory
                            .findByMaterialIdAndProjectId(m.getId(), o.getProjectId())
                            .orElseGet(
                                    () ->
                                            MaterialInventory.builder()
                                                    .materialId(m.getId())
                                                    .projectId(o.getProjectId())
                                                    .quantity(BigDecimal.ZERO)
                                                    .reservedQuantity(BigDecimal.ZERO)
                                                    .availableQuantity(BigDecimal.ZERO)
                                                    .unitCost(i.getUnitPrice())
                                                    .totalValue(BigDecimal.ZERO)
                                                    .unit(m.getUnit())
                                                    .warehouseLocation("Project site")
                                                    .status(
                                                            MaterialInventory.InventoryStatus
                                                                    .IN_STOCK)
                                                    .build());
            BigDecimal oldQty = row.getQuantity();
            BigDecimal newQty = oldQty.add(i.getQuantity());
            BigDecimal oldValue =
                    row.getUnitCost() == null
                            ? BigDecimal.ZERO
                            : row.getUnitCost().multiply(oldQty);
            row.setUnitCost(
                    oldValue.add(i.getUnitPrice().multiply(i.getQuantity()))
                            .divide(newQty, 2, RoundingMode.HALF_UP));
            row.setQuantity(newQty);
            BigDecimal reserved =
                    row.getReservedQuantity() == null ? BigDecimal.ZERO : row.getReservedQuantity();
            row.setAvailableQuantity(newQty.subtract(reserved));
            row.setTotalValue(row.getUnitCost().multiply(newQty).setScale(2, RoundingMode.HALF_UP));
            row.setStatus(MaterialInventory.InventoryStatus.IN_STOCK);
            row.setNotes("Received from supplier orders (latest " + o.getOrderNumber() + ")");
            inventory.save(row);
        }
        o.setSiteStockedAt(LocalDateTime.now());
        orders.save(o);
    }

    /** The material record the supplier's listing stands for, created on first delivery. */
    Material materialFor(ProductOrder o, ProductOrderItem i) {
        MarketListing l = i.getListing();
        if (l != null && l.getMaterialId() != null) {
            Optional<Material> linked = materials.findById(l.getMaterialId());
            if (linked.isPresent()) return linked.get();
        }
        UUID supplier = o.getSeller().getId();
        return materials.findBySupplierId(supplier).stream()
                .filter(m -> m.getName().equalsIgnoreCase(i.getTitle()))
                .findFirst()
                .orElseGet(
                        () ->
                                materials.save(
                                        Material.builder()
                                                .supplierId(supplier)
                                                .name(i.getTitle())
                                                .category(
                                                        l != null && l.getCategory() != null
                                                                ? l.getCategory().getNameEn()
                                                                : "Materials")
                                                .unit(i.getUnit() != null ? i.getUnit() : "unit")
                                                .unitPrice(i.getUnitPrice())
                                                .availableQuantity(0)
                                                .status(Material.MaterialStatus.AVAILABLE)
                                                .brand(l != null ? l.getBrand() : null)
                                                .build()));
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<ProductOrder> pending =
                orders.findByProjectIdIsNotNullAndSiteStockedAtIsNullAndStatusIn(
                        List.of(ProductOrder.Status.DELIVERED, ProductOrder.Status.COMPLETED));
        pending.forEach(this::receive);
        if (!pending.isEmpty())
            log.info("Added {} delivered project orders to site inventory", pending.size());
    }
}
