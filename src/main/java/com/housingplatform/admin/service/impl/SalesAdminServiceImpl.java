package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.dto.OpenDispute;
import com.housingplatform.admin.dto.RefundOwed;
import com.housingplatform.admin.service.SalesAdminService;
import com.housingplatform.market.dto.MarketOrderDtos.ProductOrderResponse;
import com.housingplatform.market.service.ProductOrderService;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PurchaseBalancePayment;
import com.housingplatform.purchase.domain.PurchaseDeposit;
import com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository;
import com.housingplatform.purchase.repository.PurchaseBalancePaymentRepository;
import com.housingplatform.purchase.repository.PurchaseDepositRepository;
import com.housingplatform.purchase.service.PurchaseLedgerBook;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link SalesAdminService}. */
@Service
@RequiredArgsConstructor
public class SalesAdminServiceImpl implements SalesAdminService {

    private final PurchaseDepositRepository deposits;
    private final PurchaseBalancePaymentRepository balancePayments;
    private final PropertyPurchaseOrderRepository propertyOrders;
    private final ProductOrderService productOrders;

    /** Optional so the service still builds in unit tests that do not exercise the ledger. */
    private PurchaseLedgerBook ledgerBook;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLedgerBook(PurchaseLedgerBook ledgerBook) {
        this.ledgerBook = ledgerBook;
    }

    /** Brings the ledger up to date with this order's money. */
    private void post(PropertyPurchaseOrder order) {
        if (ledgerBook != null) {
            ledgerBook.sync(order);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefundOwed> refundsOwed() {
        List<RefundOwed> owed = new ArrayList<>();
        for (PurchaseDeposit d :
                deposits.findByStatusOrderByUpdatedAtAsc(
                        PurchaseDeposit.DepositStatus.REFUND_PENDING)) {
            PropertyPurchaseOrder o = d.getPurchaseOrder();
            owed.add(
                    new RefundOwed(
                            "PROPERTY_DEPOSIT",
                            o.getId(),
                            o.getOrderNumber(),
                            null,
                            d.getRefundAmount() != null ? d.getRefundAmount() : d.getAmount(),
                            d.getCurrency().getCode(),
                            contact(o.getContactPhone(), o.getContactEmail()),
                            o.getRefundAccount(),
                            d.getUpdatedAt()));
        }
        for (PurchaseBalancePayment p :
                balancePayments.findByStatusOrderByUpdatedAtAsc(
                        PurchaseBalancePayment.Status.REFUND_PENDING)) {
            PropertyPurchaseOrder o = p.getPurchaseOrder();
            owed.add(
                    new RefundOwed(
                            "PROPERTY_BALANCE",
                            o.getId(),
                            o.getOrderNumber(),
                            p.getId(),
                            p.getAmount(),
                            p.getCurrency().getCode(),
                            contact(o.getContactPhone(), o.getContactEmail()),
                            o.getRefundAccount(),
                            p.getUpdatedAt()));
        }
        for (ProductOrderResponse o : productOrders.refundsOwed()) {
            owed.add(
                    new RefundOwed(
                            "MARKET_ORDER",
                            o.getId(),
                            o.getOrderNumber(),
                            null,
                            o.getRefundAmount(),
                            o.getCurrency(),
                            contact(o.getContactPhone(), o.getContactEmail()),
                            o.getRefundAccount(),
                            o.getUpdatedAt()));
        }
        owed.sort(
                Comparator.comparing(
                        RefundOwed::since, Comparator.nullsLast(Comparator.naturalOrder())));
        return owed;
    }

    @Override
    @Transactional
    public void balanceRefundSent(UUID paymentId, String reference) {
        PurchaseBalancePayment p =
                balancePayments
                        .findById(paymentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId));
        if (p.getStatus() != PurchaseBalancePayment.Status.REFUND_PENDING) {
            throw new BusinessException("No refund is owed on this payment");
        }
        p.setStatus(PurchaseBalancePayment.Status.REFUNDED);
        if (reference != null && !reference.isBlank()) {
            p.setNote("Refunded: " + reference.trim());
        }
        balancePayments.save(p);
        post(p.getPurchaseOrder());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenDispute> openDisputes() {
        List<OpenDispute> open = new ArrayList<>();
        propertyOrders
                .findByDisputeStatusOrderByDisputeOpenedAtAsc(
                        PropertyPurchaseOrder.DisputeStatus.OPEN)
                .forEach(
                        o ->
                                open.add(
                                        new OpenDispute(
                                                "PROPERTY_ORDER",
                                                o.getId(),
                                                o.getOrderNumber(),
                                                String.valueOf(o.getDisputeOpenedBy()),
                                                o.getDisputeReason(),
                                                o.getDisputeOpenedAt())));
        productOrders
                .openDisputes()
                .forEach(
                        o ->
                                open.add(
                                        new OpenDispute(
                                                "MARKET_ORDER",
                                                o.getId(),
                                                o.getOrderNumber(),
                                                String.valueOf(o.getDisputeOpenedBy()),
                                                o.getDisputeReason(),
                                                o.getDisputeOpenedAt())));
        open.sort(
                Comparator.comparing(
                        OpenDispute::openedAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return open;
    }

    private static String contact(String phone, String email) {
        if (phone != null && !phone.isBlank() && email != null && !email.isBlank()) {
            return phone + " · " + email;
        }
        return phone != null && !phone.isBlank() ? phone : email;
    }
}
