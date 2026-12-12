package com.housingplatform.payment.chapa;

import com.housingplatform.payment.dto.ChapaInitializeRequest;
import com.housingplatform.payment.dto.ChapaInitializeResult;
import com.housingplatform.payment.dto.ChapaVerifyResult;

/** The two Chapa calls the platform needs. Implemented over HTTP; mocked in tests. */
public interface ChapaClient {

    boolean isConfigured();

    ChapaInitializeResult initialize(ChapaInitializeRequest request);

    ChapaVerifyResult verify(String txRef);
}
