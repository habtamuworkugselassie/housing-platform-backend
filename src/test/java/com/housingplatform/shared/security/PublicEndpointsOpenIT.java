package com.housingplatform.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * An address a handler marks as public must be open to a visitor. The handler says so with
 * {@code @AuthPolicyScope(UNSECURED)}, but the URL rules in {@code OAuth2ResourceServerConfig} run
 * first, and a broad rule there ({@code /organizations/**}) silently closed an address added later
 * ({@code /organizations/by-slug/{slug}}): visitors were told to sign in on every company page.
 * This reads the handlers themselves, so a new public address is checked without being listed.
 */
@AutoConfigureMockMvc
class PublicEndpointsOpenIT extends BaseIntegrationTest {

    @Autowired MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @Test
    void everyAddressMarkedPublicAnswersAVisitor() throws Exception {
        List<String> closed = new ArrayList<>();
        int checked = 0;
        for (var entry : mappings.getHandlerMethods().entrySet()) {
            var method = entry.getValue();
            AuthPolicyScope scope =
                    AnnotatedElementUtils.findMergedAnnotation(
                            method.getMethod(), AuthPolicyScope.class);
            if (scope == null) {
                scope =
                        AnnotatedElementUtils.findMergedAnnotation(
                                method.getBeanType(), AuthPolicyScope.class);
            }
            if (scope == null || scope.value() != AuthPolicyScope.Policy.UNSECURED) continue;
            var info = entry.getKey();
            if (!info.getMethodsCondition().getMethods().contains(RequestMethod.GET)) continue;
            for (String pattern : info.getPatternValues()) {
                // Any value will do: the question is whether the door is open, not what is behind
                // it.
                String path =
                        pattern.replaceAll(
                                        "\\{[^}/]*[iI]d[^}/]*}",
                                        "00000000-0000-0000-0000-000000000000")
                                .replaceAll("\\{[^}/]*}", "x");
                int status = mockMvc.perform(get(path)).andReturn().getResponse().getStatus();
                checked++;
                if (status == 401 || status == 403) closed.add(status + " " + pattern);
            }
        }
        assertThat(checked).isGreaterThan(20);
        assertThat(closed).as("public addresses a visitor is refused").isEmpty();
    }
}
