package com.housingplatform.purchase.service;

import com.housingplatform.purchase.domain.AgreementTemplate;
import com.housingplatform.purchase.domain.PurchaseAgreement;
import com.housingplatform.purchase.dto.AgreementTemplateResponse;
import com.housingplatform.purchase.dto.PurchaseAgreementResponse;

public interface PurchaseAgreementMapper {

    PurchaseAgreementResponse toResponse(PurchaseAgreement a, boolean withContent);

    AgreementTemplateResponse toResponse(AgreementTemplate t);
}
