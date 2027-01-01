package com.housingplatform.shared.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.repository.UserRepository;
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
 * Holds an account that signed in with the shared starting password to one thing: choosing its own
 * (the owner, 2027-01-01). The starting password of the seeded company accounts is the same for all
 * of them and is written down, so whoever knows it could sign in as any company that has not
 * changed it. While {@code User.mustChangePassword} is set, every request of that account, reads
 * included, is refused except reading its own account, changing its password and the sign-in
 * addresses. The website and the app act on {@link #CODE} and open the password form.
 *
 * <p>The flag is read from the database on each signed-in request, not from the token, so it holds
 * for tokens issued before it was set and ends the moment the password is changed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    public static final String ERROR = "Password change required";

    /** The {@code code} of the refusal; the website and the app recognise it. */
    public static final String CODE = "PASSWORD_CHANGE_REQUIRED";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final UserRepository userRepository;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if ("OPTIONS".equals(method) || path == null) {
            return true;
        }
        return path.startsWith("/api/v1/auth/")
                || ("GET".equals(method) && path.equals("/api/v1/users/me"))
                || ("POST".equals(method) && path.equals("/api/v1/users/me/password"));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        UUID userId = UserContext.getCurrentUserIdOrNull();
        if (userId != null && userRepository.existsByIdAndMustChangePasswordTrue(userId)) {
            log.debug(
                    "Account {} on the starting password blocked from {} {}",
                    userId,
                    request.getMethod(),
                    request.getRequestURI());
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("timestamp", LocalDateTime.now().toString());
            body.put("status", HttpServletResponse.SC_FORBIDDEN);
            body.put("error", ERROR);
            body.put("code", CODE);
            body.put(
                    "message",
                    "You signed in with the starting password your account was given. Choose"
                            + " your own password to continue.");
            body.put("path", request.getRequestURI());
            OBJECT_MAPPER.writeValue(response.getWriter(), body);
            return;
        }
        filterChain.doFilter(request, response);
    }
}
