package com.housingplatform.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.payment.chapa.ChapaClient;
import com.housingplatform.payment.chapa.ChapaPaymentHandler;
import com.housingplatform.payment.chapa.ChapaProperties;
import com.housingplatform.payment.config.PaymentsProperties;
import com.housingplatform.payment.service.PaymentGateway;
import com.housingplatform.payment.service.impl.PaymentGatewayImpl;
import java.util.List;

/** The real gateway over a (mocked) Chapa client, so tests stub Chapa and exercise the routing. */
public final class PaymentGatewayFixture {

    private PaymentGatewayFixture() {}

    public static PaymentGateway over(ChapaClient chapa) {
        return over(chapa, new ChapaProperties(), new PaymentsProperties());
    }

    public static PaymentGateway over(
            ChapaClient chapa, ChapaProperties chapaProperties, PaymentsProperties payments) {
        return new PaymentGatewayImpl(
                List.of(new ChapaPaymentHandler(chapa, chapaProperties, new ObjectMapper())),
                payments);
    }
}
