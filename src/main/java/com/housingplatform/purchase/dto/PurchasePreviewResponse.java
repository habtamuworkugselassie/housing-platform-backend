package com.housingplatform.purchase.dto;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.property.dto.PropertyDocumentResponse;
import com.housingplatform.purchase.domain.AgreementTemplate;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.domain.PurchaseOrderFinancing;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** What a purchase order on this property would look like, computed without side effects. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PurchasePreviewResponse {
    private UUID propertyId;
    private BigDecimal listedPrice;
    private Currency currency;

    /** The type an order would get with {@code useFinancing} left unset. */
    private PropertyPurchaseOrder.PurchaseType purchaseType;

    private boolean financingAvailable;
    private List<FinancingOption> financingOffers;

    /**
     * Agreements the buyer must sign inside the create call, rendered for this buyer and property.
     */
    private List<AgreementPreview> agreementsToSign;

    /**
     * The property's verified official documents (title deed, lease contract) listed in Annex A of
     * the Promise to Purchase. Only for signed-in users; null for visitors.
     */
    private List<PropertyDocumentResponse> documents;

    /**
     * The provider's service fee (markup + VAT on price and markup), paid once the seller accepts;
     * null when no markup is configured.
     */
    private FeeQuote fees;

    /**
     * The signed-in buyer's open order on this property, if any. A buyer has at most one open order
     * per property, so the form shows this order instead of starting another one.
     */
    private ExistingOrder existingOrder;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExistingOrder {
        private UUID id;
        private String orderNumber;
        private PropertyPurchaseOrder.PurchaseOrderStatus status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FeeQuote {
        private BigDecimal markupPercent;
        private BigDecimal markupAmount;
        private BigDecimal vatRate;
        private BigDecimal vatAmount;
        private BigDecimal total;
        private Currency currency;
    }

    /** The reservation deposit an order would require; null when deposits are disabled. */
    private DepositQuote deposit;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepositQuote {
        private BigDecimal amount;
        private Currency currency;

        /** False when online checkout is not configured on this server. */
        private boolean checkoutAvailable;

        /** Methods the buyer can pick before checkout, in display order. */
        private List<PaymentChannel> paymentMethods;

        /** When paying an ETB deposit in USD: the ETB amount it stands for and the rate used. */
        private BigDecimal baseAmount;

        private Currency baseCurrency;
        private BigDecimal exchangeRate;

        /**
         * What the deposit would be in USD by international card, when that option is on and the
         * quote is in ETB; null otherwise.
         */
        private BigDecimal usdAmount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AgreementPreview {
        private UUID templateId;
        private AgreementTemplate.AgreementType type;
        private Integer version;
        private String title;

        /** Rendered Markdown. The order number reads "to be assigned" until the order exists. */
        private String content;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FinancingOption {
        private UUID financingOfferId;
        private UUID bankId;
        private String bankName;
        private UUID creditProductId;
        private String creditProductName;
        private PurchaseOrderFinancing.OfferLevel offerLevel;
        private BigDecimal interestRate;
        private BigDecimal ltvRatio;
        private Integer minTenureMonths;
        private Integer maxTenureMonths;
        private BigDecimal minFinanceableAmount;
        private BigDecimal maxFinanceableAmount;
        private BigDecimal minimumDownPayment;
        private boolean partialFinancingAllowed;
        private boolean recommended;
    }
}
