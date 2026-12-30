package com.housingplatform.shared.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.OrganizationJoinRequest;
import com.housingplatform.identity.repository.OrganizationJoinRequestRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps a user who is waiting for a company to approve their join request read-only. While a {@link
 * OrganizationJoinRequest.Status#PENDING} request exists for the signed-in user, every
 * state-changing request (POST/PUT/PATCH/DELETE) under {@code /api/v1} is refused, so they can
 * browse the company's workspace but change nothing until the company's admin approves them.
 * Approval removes the pending request and this gate lets them write.
 *
 * <p>Reads (GET/HEAD/OPTIONS) always pass. A small allowlist lets them still sign out, withdraw
 * their own request and edit their own account ({@code /users/me/**}). Like {@link
 * ScopeAuthorizationFilter}, it writes the denial directly because the exception-translation filter
 * is downstream.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingMembershipFilter extends OncePerRequestFilter {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final OrganizationJoinRequestRepository joinRequestRepository;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        // Reads never change anything; let them through without a lookup.
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            return true;
        }
        String path = request.getRequestURI();
        if (path == null) {
            return true;
        }
        // Signing out, managing one's own join request and editing one's own account (profile,
        // password, deleting it) stay possible while pending; only the company is read-only.
        return path.startsWith("/api/v1/auth/")
                || path.contains("/join-requests")
                || path.equals("/api/v1/users/me")
                || path.startsWith("/api/v1/users/me/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        UUID userId = UserContext.getCurrentUserIdOrNull();
        if (userId != null
                && joinRequestRepository.existsByUserIdAndStatus(
                        userId, OrganizationJoinRequest.Status.PENDING)) {
            log.debug(
                    "Pending member {} blocked from {} {}",
                    userId,
                    request.getMethod(),
                    request.getRequestURI());
            deny(
                    request,
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "Membership pending approval",
                    "Your request to join the company is waiting for the company's admin to approve"
                            + " it. You have read-only access until then.");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void deny(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String error,
            String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status);
        body.put("error", error);
        body.put("message", message);
        body.put("path", request.getRequestURI());
        OBJECT_MAPPER.writeValue(response.getWriter(), body);
    }
}
