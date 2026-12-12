package com.housingplatform.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.payment.chapa.ChapaClient;
import com.housingplatform.payment.chapa.ChapaProperties;
import com.housingplatform.payment.chapa.ChapaSignature;
import com.housingplatform.payment.config.PaymentsProperties;
import com.housingplatform.payment.domain.NotificationOutcome;
import com.housingplatform.payment.service.PaymentReferenceOwner;
import com.housingplatform.payment.service.impl.PaymentNotificationServiceImpl;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A provider's notification reaches the flow that owns the payment, and only when authentic. */
class PaymentNotificationServiceImplTest {

    private static final String SECRET = "whsec-test";

    private PaymentReferenceOwner deposits;
    private PaymentReferenceOwner balances;
    private PaymentNotificationServiceImpl service;

    @BeforeEach
    void setUp() {
        ChapaProperties chapa = new ChapaProperties();
        chapa.setWebhookSecret(SECRET);
        deposits = mock(PaymentReferenceOwner.class);
        balances = mock(PaymentReferenceOwner.class);
        service =
                new PaymentNotificationServiceImpl(
                        PaymentGatewayFixture.over(
                                mock(ChapaClient.class), chapa, new PaymentsProperties()),
                        List.of(deposits, balances));
    }

    private static Map<String, String> signed(String body) {
        return Map.of("x-chapa-signature", ChapaSignature.hmacSha256Hex(SECRET, body));
    }

    @Test
    void rejectsUnsignedAndMisSignedNotifications() {
        String body = "{\"tx_ref\":\"PPO-1-DEP1-ABC\"}";
        assertThat(service.receive("chapa", Map.of(), body))
                .isEqualTo(NotificationOutcome.REJECTED);
        String wrong = ChapaSignature.hmacSha256Hex("other-secret", body);
        assertThat(service.receive("chapa", Map.of("x-chapa-signature", wrong), body))
                .isEqualTo(NotificationOutcome.REJECTED);
        verify(deposits, never()).handleProviderNotification(any());
    }

    @Test
    void passesAChapaGlobalNotificationToTheOwnerOfThePayment() {
        String body =
                "{\"webhook_type\":\"payment\",\"status\":\"success\","
                        + "\"merchant_reference\":\"3F9A1C2B-B1-7K2Q\",\"chapa_reference\":\"CH1\"}";
        when(balances.ownsTxRef("3F9A1C2B-B1-7K2Q")).thenReturn(true);

        assertThat(service.receive("chapa", signed(body), body))
                .isEqualTo(NotificationOutcome.ACCEPTED);

        verify(balances).handleProviderNotification("3F9A1C2B-B1-7K2Q");
        verify(deposits, never()).handleProviderNotification(any());
    }

    @Test
    void anAuthenticNotificationForAnUnknownPaymentIsAcknowledgedAndIgnored() {
        String body = "{\"tx_ref\":\"NOT-OURS\"}";
        assertThat(service.receive("chapa", signed(body), body))
                .isEqualTo(NotificationOutcome.ACCEPTED);
        verify(deposits, never()).handleProviderNotification(any());
        verify(balances, never()).handleProviderNotification(any());
    }

    @Test
    void aNotificationWithoutAReferenceIsMalformed() {
        String body = "{\"status\":\"success\"}";
        assertThat(service.receive("chapa", signed(body), body))
                .isEqualTo(NotificationOutcome.MALFORMED);
    }

    @Test
    void anAddressForAProviderWeDoNotUseIsNotFound() {
        assertThat(service.receive("paypal", Map.of(), "{}"))
                .isEqualTo(NotificationOutcome.UNKNOWN_PROVIDER);
    }
}
