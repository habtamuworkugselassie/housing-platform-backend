package com.housingplatform.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class PublicAuthEndpointsTest {

    @AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
    static class Auth {
        public void login() {}

        @AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
        public void chooseRole() {}
    }

    static class Undeclared {
        public void added() {}
    }

    @AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
    static class Elsewhere {
        public void list() {}
    }

    private PublicAuthEndpoints endpoints;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
        handlers.put(at("/api/v1/auth/login"), new HandlerMethod(new Auth(), "login"));
        handlers.put(at("/api/v1/auth/choose-role"), new HandlerMethod(new Auth(), "chooseRole"));
        handlers.put(at("/api/v1/auth/added"), new HandlerMethod(new Undeclared(), "added"));
        handlers.put(at("/api/v1/properties"), new HandlerMethod(new Elsewhere(), "list"));
        RequestMappingHandlerMapping mapping = mock(RequestMappingHandlerMapping.class);
        when(mapping.getHandlerMethods()).thenReturn(handlers);
        ObjectProvider<RequestMappingHandlerMapping> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(mapping);
        endpoints = new PublicAuthEndpoints(provider);
    }

    private static RequestMappingInfo at(String path) {
        return RequestMappingInfo.paths(path).build();
    }

    private boolean open(String path) {
        return endpoints.matches(new MockHttpServletRequest("POST", path));
    }

    @Test
    void anAuthAddressWhoseHandlerIsUnsecuredIsPublic() {
        assertThat(open("/api/v1/auth/login")).isTrue();
    }

    @Test
    void anAuthAddressThatNeedsTheSignedInUserIsNot() {
        assertThat(open("/api/v1/auth/choose-role")).isFalse();
    }

    @Test
    void anAuthAddressThatDeclaresNothingIsNotPublic() {
        assertThat(open("/api/v1/auth/added")).isFalse();
    }

    @Test
    void anAddressNobodyHandlesIsNotPublic() {
        assertThat(open("/api/v1/auth/unknown")).isFalse();
        assertThat(open("/api/v1/authority")).isFalse();
    }

    @Test
    void onlyAuthAddressesAreAnswered() {
        assertThat(open("/api/v1/properties")).isFalse();
    }
}
