package com.housingplatform.payment.api;

import com.housingplatform.payment.service.PaymentNotificationService;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where payment providers post their notifications: one address per provider, {@code
 * /api/v1/payments/{provider}/webhook}. Always answers quickly; the work is a verify call.
 */
@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
@Hidden
public class PaymentWebhookController {

    private final PaymentNotificationService notifications;

    @PostMapping("/{provider}/webhook")
    @AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
    public ResponseEntity<Void> webhook(
            @PathVariable String provider,
            @RequestBody String payload,
            @RequestHeader HttpHeaders headers) {
        Map<String, String> lower = new HashMap<>();
        headers.forEach(
                (name, values) -> {
                    if (!values.isEmpty()) {
                        lower.put(name.toLowerCase(Locale.ROOT), values.get(0));
                    }
                });
        return switch (notifications.receive(provider, lower, payload)) {
            case ACCEPTED -> ResponseEntity.ok().build();
            case REJECTED -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            case MALFORMED -> ResponseEntity.badRequest().build();
            case UNKNOWN_PROVIDER -> ResponseEntity.notFound().build();
        };
    }
}
