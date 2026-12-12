package com.housingplatform.market.repository;

import com.housingplatform.market.domain.ProductOrder;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface ProductOrderRepository
        extends JpaRepository<ProductOrder, UUID>, JpaSpecificationExecutor<ProductOrder> {
    Optional<ProductOrder> findByTxRef(String txRef);

    boolean existsByOrderNumber(String orderNumber);

    List<ProductOrder> findByBuyerUserIdOrderByCreatedAtDesc(UUID buyerUserId);

    List<ProductOrder> findBySellerIdOrderByCreatedAtDesc(UUID sellerId);

    List<ProductOrder> findByProjectIdOrderByCreatedAtDesc(UUID projectId);

    List<ProductOrder> findByProjectIdInOrderByCreatedAtDesc(java.util.Collection<UUID> projectIds);

    List<ProductOrder> findByProjectIdIsNotNullOrderByCreatedAtDesc();

    List<ProductOrder> findByProjectIdIsNotNullAndSiteStockedAtIsNullAndStatusIn(
            java.util.Collection<ProductOrder.Status> statuses);

    long countBySellerIdAndStatus(UUID sellerId, ProductOrder.Status status);

    java.util.List<ProductOrder> findByRefundStatusOrderByUpdatedAtAsc(
            ProductOrder.RefundStatus refundStatus);

    java.util.List<ProductOrder> findByDisputeStatusOrderByDisputeOpenedAtAsc(
            ProductOrder.DisputeStatus disputeStatus);
}
