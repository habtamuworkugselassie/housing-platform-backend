package com.housingplatform.market.repository;

import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.ProductOrderItem;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ProductOrderItemRepository extends JpaRepository<ProductOrderItem, UUID> {

    /** Quantity per bill line on orders in any of the given statuses: [boqItemId, sum]. */
    @Query(
            "SELECT i.boqItemId, SUM(i.quantity) FROM ProductOrderItem i WHERE i.boqItemId IN :ids AND i.order.status IN :statuses GROUP BY i.boqItemId")
    List<Object[]> sumByBoqItem(
            @Param("ids") Collection<UUID> ids,
            @Param("statuses") Collection<ProductOrder.Status> statuses);

    default java.util.Map<UUID, BigDecimal> quantities(
            Collection<UUID> ids, Collection<ProductOrder.Status> statuses) {
        java.util.Map<UUID, BigDecimal> out = new java.util.HashMap<>();
        if (ids == null || ids.isEmpty()) return out;
        for (Object[] row : sumByBoqItem(ids, statuses))
            out.put((UUID) row[0], (BigDecimal) row[1]);
        return out;
    }

    List<ProductOrder.Status> COUNTED =
            List.of(
                    ProductOrder.Status.PLACED,
                    ProductOrder.Status.ACCEPTED,
                    ProductOrder.Status.PAID,
                    ProductOrder.Status.DISPATCHED,
                    ProductOrder.Status.DELIVERED,
                    ProductOrder.Status.COMPLETED);
    List<ProductOrder.Status> RECEIVED =
            List.of(ProductOrder.Status.DELIVERED, ProductOrder.Status.COMPLETED);

    /** Ordered so far: everything except rejected and cancelled orders. */
    default java.util.Map<UUID, BigDecimal> ordered(Collection<UUID> ids) {
        return quantities(ids, COUNTED);
    }

    default java.util.Map<UUID, BigDecimal> delivered(Collection<UUID> ids) {
        return quantities(ids, RECEIVED);
    }
}
