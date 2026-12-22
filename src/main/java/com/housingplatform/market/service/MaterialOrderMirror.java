package com.housingplatform.market.service;

import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.domain.Material;
import com.housingplatform.construction.domain.MaterialOrder;
import com.housingplatform.construction.domain.MaterialOrderItem;
import com.housingplatform.construction.repository.ConstructionProjectRepository;
import com.housingplatform.construction.repository.MaterialOrderRepository;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.ProductOrderItem;
import com.housingplatform.market.repository.ProductOrderRepository;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the construction module's material orders in step with marketplace orders placed for a
 * project: every such order has a material order beside it, created when it is placed and moved
 * along as the order's status changes, so the project's material orders list is complete.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MaterialOrderMirror implements ApplicationRunner {

    private final MaterialOrderRepository materialOrders;
    private final ConstructionProjectRepository projects;
    private final ProductOrderRepository productOrders;
    private final SiteStockService siteStock;

    static MaterialOrder.OrderStatus map(ProductOrder.Status s) {
        return switch (s) {
            case PLACED -> MaterialOrder.OrderStatus.PENDING;
            case ACCEPTED, PAID -> MaterialOrder.OrderStatus.CONFIRMED;
            case DISPATCHED -> MaterialOrder.OrderStatus.SHIPPED;
            case DELIVERED, COMPLETED -> MaterialOrder.OrderStatus.DELIVERED;
            case REJECTED, CANCELLED -> MaterialOrder.OrderStatus.CANCELLED;
        };
    }

    /** Creates or updates the material order for a project order. */
    @Transactional
    public void sync(ProductOrder o) {
        if (o.getProjectId() == null) return;
        MaterialOrder m = materialOrders.findByProductOrderId(o.getId()).orElse(null);
        boolean fresh = m == null;
        if (fresh) {
            ConstructionProject project = projects.findById(o.getProjectId()).orElse(null);
            if (project == null) return;
            m =
                    MaterialOrder.builder()
                            .productOrderId(o.getId())
                            .orderNumber("MO-" + o.getOrderNumber())
                            .project(project)
                            .supplierId(o.getSeller().getId())
                            .orderedBy(o.getBuyerUserId())
                            .orderDate(
                                    o.getCreatedAt() != null
                                            ? o.getCreatedAt().toLocalDate()
                                            : com.housingplatform.shared.util.PlatformTime.today())
                            .subtotal(o.getSubtotal())
                            .taxAmount(o.getVatAmount())
                            .shippingCost(BigDecimal.ZERO)
                            .totalAmount(o.getTotal())
                            .currency(currency(o.getCurrency()))
                            .notes(o.getNotes())
                            .deliveryAddress(o.getDeliveryAddress())
                            .deliveryCity(o.getDeliveryRegion())
                            .deliveryCountry("Ethiopia")
                            .build();
            int seq = 1;
            for (ProductOrderItem i : o.getItems()) {
                Material mat = siteStock.materialFor(o, i);
                m.getItems()
                        .add(
                                MaterialOrderItem.builder()
                                        .order(m)
                                        .materialId(mat.getId())
                                        .materialName(i.getTitle())
                                        .category(mat.getCategory())
                                        .unit(i.getUnit() != null ? i.getUnit() : mat.getUnit())
                                        .quantity(i.getQuantity())
                                        .unitPrice(i.getUnitPrice())
                                        .totalPrice(i.getLineTotal())
                                        .receivedQuantity(BigDecimal.ZERO)
                                        .sequence(seq++)
                                        .build());
            }
        }
        MaterialOrder.OrderStatus status = map(o.getStatus());
        m.setStatus(status);
        if (status == MaterialOrder.OrderStatus.DELIVERED) {
            m.setActualDeliveryDate(
                    o.getDeliveredAt() != null
                            ? o.getDeliveredAt().toLocalDate()
                            : com.housingplatform.shared.util.PlatformTime.today());
            m.getItems().forEach(i -> i.setReceivedQuantity(i.getQuantity()));
        }
        materialOrders.save(m);
    }

    private static Currency currency(String c) {
        try {
            return Currency.valueOf(c);
        } catch (RuntimeException e) {
            return Currency.ETB;
        }
    }

    /** Catches up project orders placed before material orders were mirrored. */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<ProductOrder> all = productOrders.findByProjectIdIsNotNullOrderByCreatedAtDesc();
        int n = 0;
        for (ProductOrder o : all) {
            if (materialOrders.findByProductOrderId(o.getId()).isEmpty()) {
                sync(o);
                n++;
            }
        }
        if (n > 0) log.info("Created {} material orders for existing project orders", n);
    }
}
