package com.housingplatform.shared.security;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashSet;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Which addresses under {@code /api/v1/auth} a visitor may call.
 *
 * <p>Sign-in, registration and password reset must answer a caller whose token is missing, expired
 * or malformed, so they are served by the public filter chain, which reads no token. Every other
 * address under {@code /api/v1/auth} goes through the main chain like the rest of the API: its
 * token is read and {@link ScopeAuthorizationFilter} applies its {@link AuthPolicyScope}.
 *
 * <p>The answer is read from the handlers themselves: an address is public when its handler's
 * policy is {@code UNSECURED}. There is no list to keep in step. Before this, everything under
 * {@code /api/v1/auth} was skipped by both chains, so an endpoint added there was open whatever it
 * declared, and one that needed the signed-in user never saw a token.
 */
@Component
public class PublicAuthEndpoints {

    public static final String PREFIX = "/api/v1/auth";

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider;
    private volatile Set<String> paths;

    public PublicAuthEndpoints(
            @Qualifier("requestMappingHandlerMapping")
                    ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider) {
        this.handlerMappingProvider = handlerMappingProvider;
    }

    /** True for an address under {@code /api/v1/auth} whose handler is open to visitors. */
    public boolean matches(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null && path.startsWith(PREFIX) && paths().contains(path);
    }

    private Set<String> paths() {
        Set<String> known = paths;
        if (known == null) {
            known = read();
            paths = known;
        }
        return known;
    }

    private Set<String> read() {
        Set<String> open = new HashSet<>();
        handlerMappingProvider
                .getObject()
                .getHandlerMethods()
                .forEach(
                        (mapping, handler) -> {
                            if (policy(handler) != AuthPolicyScope.Policy.UNSECURED) {
                                return;
                            }
                            for (String path : mapping.getDirectPaths()) {
                                if (path.startsWith(PREFIX)) {
                                    open.add(path);
                                }
                            }
                        });
        return Set.copyOf(open);
    }

    /** The method's own policy, or else its controller's. */
    private static AuthPolicyScope.Policy policy(HandlerMethod handler) {
        AuthPolicyScope scope =
                AnnotatedElementUtils.findMergedAnnotation(
                        handler.getMethod(), AuthPolicyScope.class);
        if (scope == null) {
            scope =
                    AnnotatedElementUtils.findMergedAnnotation(
                            handler.getBeanType(), AuthPolicyScope.class);
        }
        return scope == null ? null : scope.value();
    }
}
