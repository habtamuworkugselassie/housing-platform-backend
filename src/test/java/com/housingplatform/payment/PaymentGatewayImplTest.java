package com.housingplatform.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.payment.config.PaymentsProperties;
import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import com.housingplatform.payment.dto.CheckoutRequest;
import com.housingplatform.payment.dto.CheckoutSession;
import com.housingplatform.payment.service.PaymentProviderHandler;
import com.housingplatform.payment.service.impl.PaymentGatewayImpl;
import com.housingplatform.shared.exception.BusinessException;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The gateway picks the provider; callers never do. */
class PaymentGatewayImplTest {

    private static PaymentProviderHandler chapa(boolean configured) {
        PaymentProviderHandler h = mock(PaymentProviderHandler.class);
        when(h.supports()).thenReturn(PaymentProvider.CHAPA);
        when(h.isConfigured()).thenReturn(configured);
        when(h.channels("ETB")).thenReturn(EnumSet.allOf(PaymentChannel.class));
        when(h.channels("USD")).thenReturn(EnumSet.of(PaymentChannel.CARD));
        return h;
    }

    private static CheckoutRequest request(String currency, PaymentChannel channel) {
        return new CheckoutRequest(
                new BigDecimal("1200.00"),
                currency,
                "REF-1",
                "a@b.et",
                "A",
                "B",
                null,
                "https://x",
                "Deposit",
                "Deposit",
                channel);
    }

    @Test
    void opensTheCheckoutWithTheProviderThatOffersTheChannelAndTellsItWhereToReport() {
        PaymentProviderHandler chapa = chapa(true);
        when(chapa.initialize(any(), any())).thenReturn("https://checkout/x");
        PaymentsProperties props = new PaymentsProperties();
        props.setPublicApiBaseUrl("https://api.example.et/");

        CheckoutSession session =
                new PaymentGatewayImpl(List.of(chapa), props)
                        .initialize(request("ETB", PaymentChannel.TELEBIRR));

        assertThat(session.provider()).isEqualTo(PaymentProvider.CHAPA);
        assertThat(session.checkoutUrl()).isEqualTo("https://checkout/x");
        verify(chapa).initialize(any(), eq("https://api.example.et/api/v1/payments/chapa/webhook"));
    }

    @Test
    void offersOnlyWhatAProviderCanCollectInTheCurrency() {
        PaymentGatewayImpl gateway =
                new PaymentGatewayImpl(List.of(chapa(true)), new PaymentsProperties());
        assertThat(gateway.channels("USD")).containsExactly(PaymentChannel.CARD);
        assertThat(gateway.channels("ETB")).containsExactly(PaymentChannel.values());
    }

    @Test
    void refusesAChannelNoConfiguredProviderOffers() {
        PaymentGatewayImpl unconfigured =
                new PaymentGatewayImpl(List.of(chapa(false)), new PaymentsProperties());
        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.initialize(request("ETB", PaymentChannel.MPESA)))
                .isInstanceOf(BusinessException.class);

        PaymentGatewayImpl configured =
                new PaymentGatewayImpl(List.of(chapa(true)), new PaymentsProperties());
        assertThatThrownBy(() -> configured.initialize(request("USD", PaymentChannel.TELEBIRR)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void aPaymentFromBeforeProvidersWereRecordedIsVerifiedWithChapa() {
        PaymentProviderHandler chapa = chapa(true);
        new PaymentGatewayImpl(List.of(chapa), new PaymentsProperties()).verify(null, "REF-1");
        verify(chapa).verify("REF-1");
    }

    @Test
    void twoHandlersForOneProviderIsAConfigurationError() {
        assertThatThrownBy(
                        () ->
                                new PaymentGatewayImpl(
                                        List.of(chapa(true), chapa(true)),
                                        new PaymentsProperties()))
                .isInstanceOf(IllegalStateException.class);
    }
}
