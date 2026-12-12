package com.housingplatform.payment.config;

import com.housingplatform.payment.domain.PaymentChannel;
import com.housingplatform.payment.domain.PaymentProvider;
import java.util.EnumMap;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Settings shared by every payment provider. */
@Component
@ConfigurationProperties(prefix = "payments")
@Getter
@Setter
public class PaymentsProperties {

    /** Public URL of this API; providers post their notifications under it. */
    private String publicApiBaseUrl = "";

    /**
     * Which provider carries each channel, for example {@code payments.routing.TELEBIRR=CHAPA}. A
     * channel left out goes to the first configured provider that offers it.
     */
    private Map<PaymentChannel, PaymentProvider> routing = new EnumMap<>(PaymentChannel.class);
}
