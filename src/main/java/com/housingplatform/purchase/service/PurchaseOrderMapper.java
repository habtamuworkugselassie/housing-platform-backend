package com.housingplatform.purchase.service;

import com.housingplatform.property.domain.Property;
import com.housingplatform.purchase.domain.PropertyPurchaseOrder;
import com.housingplatform.purchase.dto.EligibleOffer;
import com.housingplatform.purchase.dto.PurchaseOrderResponse;
import com.housingplatform.purchase.dto.PurchasePreviewResponse;
import com.housingplatform.shared.domain.Currency;
import java.math.BigDecimal;
import java.util.List;

/** Hand-written mapper: the response joins four aggregates, which MapStruct would only obscure. */
public interface PurchaseOrderMapper {

    PurchaseOrderResponse toResponse(PropertyPurchaseOrder order);

    PurchaseOrderResponse toResponse(PropertyPurchaseOrder order, List<String> warnings);

    PurchasePreviewResponse toPreview(
            Property property, Currency currency, BigDecimal price, List<EligibleOffer> eligible);
}
