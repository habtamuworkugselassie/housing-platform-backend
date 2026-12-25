package com.housingplatform.construction.service;

import com.housingplatform.construction.domain.MaterialOrder;
import com.housingplatform.construction.dto.MaterialOrderRequest;
import com.housingplatform.construction.dto.MaterialOrderResponse;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MaterialOrderService {
    MaterialOrderResponse createOrder(UUID userId, MaterialOrderRequest request);

    MaterialOrderResponse getOrderById(UUID id);

    MaterialOrderResponse getOrderByOrderNumber(String orderNumber);

    Page<MaterialOrderResponse> getOrdersBySupplier(
            UUID supplierId, MaterialOrder.OrderStatus status, Pageable pageable);

    Page<MaterialOrderResponse> getOrdersByProject(UUID projectId, Pageable pageable);

    /**
     * Orders the caller supplies plus orders placed for projects the caller can access (all, for
     * admins).
     */
    Page<MaterialOrderResponse> getMyOrders(MaterialOrder.OrderStatus status, Pageable pageable);

    /**
     * The orders the caller may see (one supplier's, one project's, or all of theirs), as the
     * website's table asks for them (see {@code TableQuery}).
     */
    Page<MaterialOrderResponse> getOrdersTable(
            java.util.UUID supplierId,
            java.util.UUID projectId,
            java.util.Map<String, String> params);

    MaterialOrderResponse updateOrderStatus(UUID orderId, MaterialOrder.OrderStatus status);

    MaterialOrderResponse updateOrderDelivery(UUID orderId, java.time.LocalDate deliveryDate);

    MaterialOrderResponse receiveOrderItems(
            UUID orderId, UUID itemId, java.math.BigDecimal receivedQuantity);

    void deleteOrder(UUID userId, UUID orderId);

    String generateOrderNumber();
}
