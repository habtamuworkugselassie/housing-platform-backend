package com.housingplatform.identity.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.PasswordResetToken;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.AppleIdentity;
import com.housingplatform.identity.dto.AppleLoginRequest;
import com.housingplatform.identity.dto.AuthResponse;
import com.housingplatform.identity.dto.ChooseRoleRequest;
import com.housingplatform.identity.dto.ForgotPasswordRequest;
import com.housingplatform.identity.dto.GoogleIdentity;
import com.housingplatform.identity.dto.GoogleLoginRequest;
import com.housingplatform.identity.dto.LoginRequest;
import com.housingplatform.identity.dto.OtpVerification;
import com.housingplatform.identity.dto.QuickRegistrationRequest;
import com.housingplatform.identity.dto.RegistrationRequest;
import com.housingplatform.identity.dto.ResetPasswordRequest;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.PasswordResetTokenRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.AppleIdTokenVerifier;
import com.housingplatform.identity.service.AppleTokenService;
import com.housingplatform.identity.service.AuthenticationService;
import com.housingplatform.identity.service.GoogleIdTokenVerifier;
import com.housingplatform.identity.service.OrganizationJoinRequestService;
import com.housingplatform.identity.service.PasswordResetEmailService;
import com.housingplatform.identity.service.UserPhoneLookup;
import com.housingplatform.identity.service.VerificationService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.DuplicateResourceException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.JwtTokenProvider;
import com.housingplatform.shared.security.PortalScope;
import com.housingplatform.shared.service.TokenBlacklistService;
import com.housingplatform.shared.util.PhoneNumberNormalizer;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class AuthenticationServiceImpl implements AuthenticationService {

    private static final int RESET_TOKEN_EXPIRY_HOURS = 1;
    private static final int RESET_TOKEN_BYTES = 32;

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final RealEstateAgentRepository realEstateAgentRepository;
    private final OrganizationJoinRequestService joinRequestService;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final PasswordResetEmailService passwordResetEmailService;
    private final VerificationService verificationService;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final AppleIdTokenVerifier appleIdTokenVerifier;
    private final AppleTokenService appleTokenService;
    private final TokenBlacklistService tokenBlacklistService;
    private final com.housingplatform.identity.service.StartingPassword startingPassword;

    @Value("${app.password-reset.expiry-hours:" + RESET_TOKEN_EXPIRY_HOURS + "}")
    private int resetTokenExpiryHours;

    @Override
    public AuthResponse login(LoginRequest request) {
        // Find user by email, username, or phone number
        User user =
                userRepository
                        .findByEmail(request.getUsername())
                        .or(() -> UserPhoneLookup.find(userRepository, request.getUsername()))
                        .orElseThrow(() -> new BusinessException("Invalid credentials"));

        // Verify password
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BusinessException("Invalid credentials");
        }
        // The shared starting password only opens the way to choosing another: the account is
        // held to the password change (PasswordChangeRequiredFilter) until it has its own.
        boolean onStartingPassword = startingPassword.is(request.getPassword());
        if (!Boolean.TRUE.equals(user.getPasswordSet())
                || user.isMustChangePassword() != onStartingPassword) {
            user.setPasswordSet(true); // signed in with one, so the account has a password
            user.setMustChangePassword(onStartingPassword);
            userRepository.save(user);
        }

        // Check if user account is valid (allow PENDING_VERIFICATION for newly
        // registered users)
        if (user.getStatus() == User.UserStatus.SUSPENDED
                || user.getStatus() == User.UserStatus.INACTIVE) {
            throw new BusinessException("User account is disabled");
        }

        // Extract scopes from user roles
        List<String> scopes = mapRolesToScopes(user.getRoles());

        // Extract role names
        List<String> roles = user.getRoles().stream().map(Enum::name).collect(Collectors.toList());

        UUID organizationId = resolveOrganizationIdForToken(user);

        // Generate tokens
        String accessToken =
                jwtTokenProvider.generateToken(
                        user.getId(), user.getEmail(), scopes, roles, organizationId);

        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(3600L) // 1 hour
                .refreshToken(refreshToken)
                .userId(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .scopes(scopes)
                .roles(roles)
                .passwordChangeRequired(user.isMustChangePassword())
                .build();
    }

    /**
     * Token scopes for a role set. {@link User.UserRole#SUPER_ADMIN} carries {@code admin} as well
     * so every existing {@code ADMIN_SECURED} endpoint stays reachable, plus {@code super_admin}
     * for the endpoints a plain admin must not touch.
     */
    private List<String> mapRolesToScopes(Collection<User.UserRole> roles) {
        return roles.stream()
                .flatMap(role -> mapRoleToScopes(role).stream())
                .distinct()
                .collect(Collectors.toList());
    }

    private List<String> mapRoleToScopes(User.UserRole role) {
        return switch (role) {
            case BUYER -> List.of(PortalScope.BUYER);
            case BANKER -> List.of(PortalScope.BANKER);
            case REALTOR -> List.of(PortalScope.REALTOR);
            case SUPPLIER -> List.of(PortalScope.SUPPLIER);
            case ADMIN -> List.of(PortalScope.ADMIN);
            case SUPER_ADMIN -> List.of(PortalScope.ADMIN, PortalScope.SUPER_ADMIN);
            case FINANCE_ADMIN -> List.of(PortalScope.FINANCE);
        };
    }

    /**
     * JWT {@code organization_id} claim: prefer real-estate agent linkage, else direct {@link
     * User#getOrganization()} (e.g. banker/supplier joined via registration).
     */
    private UUID resolveOrganizationIdForToken(User user) {
        Optional<RealEstateAgent> agent = realEstateAgentRepository.findByUserId(user.getId());
        if (agent.isPresent()) {
            return agent.get().getOrganizationId();
        }
        if (user.getOrganization() != null) {
            return user.getOrganization().getId();
        }
        return null;
    }

    private Organization resolveOrganizationForSelfRegistration(
            User.UserRole role, UUID organizationId) {
        Organization org =
                organizationRepository
                        .findById(organizationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", organizationId));
        if (org.getStatus() != Organization.OrganizationStatus.APPROVED) {
            throw new BusinessException(
                    "Only verified (approved) organizations can be selected during registration");
        }
        switch (role) {
            case REALTOR:
                if (org.getType() != Organization.OrganizationType.REAL_ESTATE_COMPANY) {
                    throw new BusinessException(
                            "Selected organization must be a real estate company");
                }
                break;
            case BANKER:
                if (org.getType() != Organization.OrganizationType.BANK) {
                    throw new BusinessException("Selected organization must be a bank");
                }
                break;
            case SUPPLIER:
                if (org.getType() != Organization.OrganizationType.SUPPLIER) {
                    throw new BusinessException("Selected organization must be a supplier");
                }
                break;
            default:
                throw new BusinessException(
                        "Organization can only be linked when registering as realtor, banker, or supplier");
        }
        return org;
    }

    @Override
    public AuthResponse refreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.trim().isEmpty()) {
            throw new BusinessException("Refresh token is required");
        }

        try {
            var claims = jwtTokenProvider.parseClaims(refreshToken);

            // Check if token has the refresh type claim
            Object typeClaim = claims.get("type");
            if (typeClaim == null || !"refresh".equals(typeClaim.toString())) {
                throw new BusinessException("Invalid refresh token: token is not a refresh token");
            }

            // Check if token is expired
            if (claims.getExpiration() != null
                    && claims.getExpiration().before(new java.util.Date())) {
                throw new BusinessException("Refresh token has expired. Please login again.");
            }

            String subject = claims.getSubject();
            if (subject == null || subject.trim().isEmpty()) {
                throw new BusinessException("Invalid refresh token: missing user ID");
            }

            UUID userId = UUID.fromString(subject);
            User user =
                    userRepository
                            .findById(userId)
                            .orElseThrow(() -> new BusinessException("User not found"));

            // Check if user account is valid (allow PENDING_VERIFICATION for newly
            // registered users)
            if (user.getStatus() == User.UserStatus.SUSPENDED
                    || user.getStatus() == User.UserStatus.INACTIVE) {
                throw new BusinessException("User account is disabled");
            }

            // Extract scopes and roles
            List<String> scopes = mapRolesToScopes(user.getRoles());

            List<String> roles =
                    user.getRoles().stream().map(Enum::name).collect(Collectors.toList());

            UUID organizationId = resolveOrganizationIdForToken(user);

            // Generate new tokens
            String newAccessToken =
                    jwtTokenProvider.generateToken(
                            user.getId(), user.getEmail(), scopes, roles, organizationId);

            String newRefreshToken = jwtTokenProvider.generateRefreshToken(user.getId());

            return AuthResponse.builder()
                    .accessToken(newAccessToken)
                    .tokenType("Bearer")
                    .expiresIn(3600L)
                    .refreshToken(newRefreshToken)
                    .userId(user.getId())
                    .email(user.getEmail())
                    .firstName(user.getFirstName())
                    .lastName(user.getLastName())
                    .scopes(scopes)
                    .roles(roles)
                    .build();
        } catch (BusinessException e) {
            // Re-throw business exceptions as-is
            throw e;
        } catch (IllegalArgumentException e) {
            // UUID parsing error
            throw new BusinessException("Invalid refresh token: malformed user ID");
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            throw new BusinessException("Refresh token has expired. Please login again.");
        } catch (io.jsonwebtoken.JwtException e) {
            throw new BusinessException(
                    "Invalid refresh token: "
                            + (e.getMessage() != null
                                    ? e.getMessage()
                                    : "Token validation failed"));
        } catch (Exception e) {
            throw new BusinessException(
                    "Invalid refresh token: "
                            + (e.getMessage() != null
                                    ? e.getMessage()
                                    : "Token validation failed"));
        }
    }

    @Override
    public AuthResponse quickRegister(QuickRegistrationRequest request) {
        boolean hasPhone = request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank();
        boolean hasEmail = request.getEmail() != null && !request.getEmail().isBlank();
        if (!hasPhone && !hasEmail) {
            throw new BusinessException("Enter a phone number or an email address");
        }
        // The phone is optional when an email is given: a code can always reach an email address,
        // while texting one depends on an SMS channel being configured.
        String phone = hasPhone ? PhoneNumberNormalizer.toE164(request.getPhoneNumber()) : null;
        if (phone != null
                && (userRepository.existsByPhoneNumber(phone)
                        || UserPhoneLookup.exists(userRepository, phone))) {
            throw new DuplicateResourceException(
                    "This phone number already has an account. Sign in with a code instead.");
        }
        String email = null;
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            email = request.getEmail().trim().toLowerCase();
            if (userRepository.existsByEmail(email)) {
                throw new DuplicateResourceException(
                        "This email already has an account. Please sign in.");
            }
        }

        String[] names = splitFullName(request.getFullName());
        boolean hasPassword = request.getPassword() != null && !request.getPassword().isBlank();
        // A passwordless account still needs a hash the column accepts; a random secret nobody
        // knows keeps password login impossible until the user sets one through password reset.
        String passwordHash =
                passwordEncoder.encode(hasPassword ? request.getPassword() : generateSecureToken());

        Set<User.UserRole> roles = new HashSet<>();
        roles.add(User.UserRole.BUYER);
        User user =
                User.builder()
                        .email(email)
                        .passwordHash(passwordHash)
                        .firstName(names[0])
                        .lastName(names[1])
                        .phoneNumber(phone)
                        .passwordSet(hasPassword)
                        .status(User.UserStatus.PENDING_VERIFICATION)
                        .emailVerified(false)
                        .phoneVerified(false)
                        .roles(roles)
                        .build();
        User savedUser = userRepository.save(user);

        // Best effort: the code lets the buyer confirm the phone later; a delivery problem must not
        // block the purchase they came to make.
        try {
            verificationService.sendOtp(phone != null ? phone : email, null);
        } catch (RuntimeException e) {
            log.warn(
                    "Could not send verification code to {} after quick registration",
                    phone != null ? phone : email,
                    e);
        }

        return issueTokens(savedUser);
    }

    @Override
    public AuthResponse loginWithGoogle(GoogleLoginRequest request) {
        GoogleIdentity identity = googleIdTokenVerifier.verify(request.getIdToken());
        if (identity.email() == null || identity.email().isBlank() || !identity.emailVerified()) {
            throw new BusinessException(
                    "Your Google account has no verified email address, which we need to create an account");
        }
        String email = identity.email().trim().toLowerCase();

        Optional<User> existing = userRepository.findByEmail(email);
        User user =
                existing.map(this::activateGoogleUser)
                        .orElseGet(() -> createGoogleUser(identity, email));
        AuthResponse response = issueTokens(user);
        response.setNewUser(existing.isEmpty());
        return response;
    }

    @Override
    public AuthResponse loginWithApple(AppleLoginRequest request) {
        AppleIdentity identity = appleIdTokenVerifier.verify(request.getIdentityToken());
        if (identity.subject() == null || identity.subject().isBlank()) {
            throw new BusinessException(
                    "Sign in with Apple could not be verified. Please try again.");
        }
        String email =
                identity.email() != null && !identity.email().isBlank() && identity.emailVerified()
                        ? identity.email().trim().toLowerCase()
                        : null;

        // The Apple ID that signed in before; else the account with the same verified email (as
        // with Google); else a new account.
        User user = userRepository.findByAppleSubject(identity.subject()).orElse(null);
        if (user == null && email != null) {
            user = userRepository.findByEmail(email).orElse(null);
        }
        boolean isNew = user == null;
        if (user == null) {
            if (email == null) {
                throw new BusinessException(
                        "Apple did not share an email address, which we need to create an account");
            }
            user = createAppleUser(request, email);
        } else {
            user = activateGoogleUser(user); // Apple vouches for the address the same way
        }
        user.setAppleSubject(identity.subject());
        String refreshToken = appleTokenService.refreshTokenFor(request.getAuthorizationCode());
        if (refreshToken != null) {
            user.setAppleRefreshToken(refreshToken);
        }
        AuthResponse response = issueTokens(userRepository.save(user));
        response.setNewUser(isNew);
        return response;
    }

    private User createAppleUser(AppleLoginRequest request, String email) {
        // Apple shares the name with the app only on the first sign-in; without it, the part of
        // the email before the @ stands in until the person edits their profile.
        String first = request.getGivenName() == null ? "" : request.getGivenName().trim();
        String last = request.getFamilyName() == null ? "" : request.getFamilyName().trim();
        if (first.isEmpty()) {
            first = email.contains("privaterelay.appleid.com") ? "Apple" : email.split("@")[0];
            last = email.contains("privaterelay.appleid.com") && last.isEmpty() ? "User" : last;
        }
        Set<User.UserRole> roles = new HashSet<>();
        roles.add(User.UserRole.BUYER);
        return User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(generateSecureToken()))
                .passwordSet(false)
                .firstName(first)
                .lastName(last)
                .status(User.UserStatus.ACTIVE)
                .emailVerified(true)
                .phoneVerified(false)
                .roles(roles)
                .build();
    }

    private User activateGoogleUser(User user) {
        if (user.getStatus() == User.UserStatus.SUSPENDED
                || user.getStatus() == User.UserStatus.INACTIVE) {
            throw new BusinessException("User account is disabled");
        }
        boolean changed = false;
        if (!Boolean.TRUE.equals(user.getEmailVerified())) {
            user.setEmailVerified(true); // Google vouches for the address
            changed = true;
        }
        if (user.getStatus() == User.UserStatus.PENDING_VERIFICATION) {
            user.setStatus(User.UserStatus.ACTIVE);
            changed = true;
        }
        return changed ? userRepository.save(user) : user;
    }

    private User createGoogleUser(GoogleIdentity identity, String email) {
        String first = identity.givenName();
        String last = identity.familyName();
        if (first == null || first.isBlank()) {
            String[] names =
                    splitFullName(identity.fullName() != null ? identity.fullName() : email);
            first = names[0];
            last = last != null && !last.isBlank() ? last : names[1];
        }
        Set<User.UserRole> roles = new HashSet<>();
        roles.add(User.UserRole.BUYER);
        User user =
                User.builder()
                        .email(email)
                        .passwordHash(passwordEncoder.encode(generateSecureToken()))
                        .passwordSet(false)
                        .firstName(first)
                        .lastName(last != null ? last : "")
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(true)
                        .phoneVerified(false)
                        .roles(roles)
                        .build();
        return userRepository.save(user);
    }

    /**
     * "Abebe Kebede Alemu" → first "Abebe", last "Kebede Alemu"; a single name has an empty last
     * name.
     */
    public static String[] splitFullName(String fullName) {
        String trimmed = fullName.trim().replaceAll("\\s+", " ");
        int space = trimmed.indexOf(' ');
        if (space < 0) {
            return new String[] {trimmed, ""};
        }
        return new String[] {trimmed.substring(0, space), trimmed.substring(space + 1)};
    }

    private AuthResponse issueTokens(User user) {
        List<String> scopes = mapRolesToScopes(user.getRoles());
        List<String> roles = user.getRoles().stream().map(Enum::name).collect(Collectors.toList());
        UUID organizationId = resolveOrganizationIdForToken(user);
        String accessToken =
                jwtTokenProvider.generateToken(
                        user.getId(), user.getEmail(), scopes, roles, organizationId);
        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(3600L)
                .refreshToken(jwtTokenProvider.generateRefreshToken(user.getId()))
                .userId(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .scopes(scopes)
                .roles(roles)
                .build();
    }

    @Override
    public AuthResponse register(RegistrationRequest request) {
        // Check if email already exists
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new BusinessException("Email already registered");
        }

        // Check if phone number already exists (if provided)
        if (request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()) {
            if (UserPhoneLookup.exists(userRepository, request.getPhoneNumber())) {
                throw new BusinessException("Phone number already registered");
            }
        }

        // Validate role - ADMIN / SUPER_ADMIN cannot be self-assigned
        if (request.getRole() != null && request.getRole().isPrivileged()) {
            throw new BusinessException(
                    "Admin role cannot be self-assigned. Please contact system administrator.");
        }

        // Create new user
        Set<User.UserRole> roles = new HashSet<>();
        roles.add(request.getRole());

        Organization linkedOrganization = null;
        if (request.getOrganizationId() != null) {
            linkedOrganization =
                    resolveOrganizationForSelfRegistration(
                            request.getRole(), request.getOrganizationId());
        }

        User user =
                User.builder()
                        .email(request.getEmail().toLowerCase().trim())
                        .passwordHash(passwordEncoder.encode(request.getPassword()))
                        .passwordSet(true)
                        .firstName(request.getFirstName())
                        .lastName(request.getLastName())
                        .phoneNumber(PhoneNumberNormalizer.canonical(request.getPhoneNumber()))
                        .status(
                                User.UserStatus
                                        .PENDING_VERIFICATION) // Require email verification before
                        // activation
                        .emailVerified(false)
                        .phoneVerified(false)
                        .roles(roles)
                        .organization(linkedOrganization)
                        .build();

        User savedUser = userRepository.save(user);

        // Joining an existing company needs the company admin's approval: the user is linked for
        // reading, but a pending request is created and no active membership until approved.
        if (linkedOrganization != null) {
            joinRequestService.raise(savedUser, linkedOrganization, request.getRole());
        }

        // Extract scopes from user roles
        List<String> scopes = mapRolesToScopes(savedUser.getRoles());

        // Extract role names
        List<String> roleNames =
                savedUser.getRoles().stream().map(Enum::name).collect(Collectors.toList());

        UUID organizationId = resolveOrganizationIdForToken(savedUser);

        // Generate tokens
        String accessToken =
                jwtTokenProvider.generateToken(
                        savedUser.getId(), savedUser.getEmail(), scopes, roleNames, organizationId);

        String refreshToken = jwtTokenProvider.generateRefreshToken(savedUser.getId());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(3600L) // 1 hour
                .refreshToken(refreshToken)
                .userId(savedUser.getId())
                .email(savedUser.getEmail())
                .firstName(savedUser.getFirstName())
                .lastName(savedUser.getLastName())
                .scopes(scopes)
                .roles(roleNames)
                .build();
    }

    @Override
    public AuthResponse chooseWorkspaceRole(UUID userId, ChooseRoleRequest request) {
        User user =
                userRepository
                        .findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User", userId));

        if (request.getRole() == null || request.getRole().isPrivileged()) {
            throw new BusinessException(
                    "Admin role cannot be self-assigned. Please contact system administrator.");
        }
        // Onboarding only: once the account already holds a non-buyer role or belongs to a company,
        // changing the workspace role is a support action, not a self-service one.
        boolean onlyBuyer = user.getRoles().stream().allMatch(r -> r == User.UserRole.BUYER);
        if (!onlyBuyer
                || user.getOrganization() != null
                || realEstateAgentRepository.existsByUserId(user.getId())) {
            throw new BusinessException(
                    "Your workspace role is already set. Contact support to change it.");
        }

        Organization linkedOrganization = null;
        if (request.getOrganizationId() != null) {
            linkedOrganization =
                    resolveOrganizationForSelfRegistration(
                            request.getRole(), request.getOrganizationId());
        }

        Set<User.UserRole> roles = new HashSet<>();
        roles.add(request.getRole());
        user.setRoles(roles);
        user.setOrganization(linkedOrganization);
        User savedUser = userRepository.save(user);

        // Joining an existing company needs the company admin's approval: link the user for reading
        // now (so they can browse the workspace), but create a pending request and no active
        // membership. Creating a brand-new company (no organizationId) stays immediate read-write.
        if (linkedOrganization != null) {
            joinRequestService.raise(savedUser, linkedOrganization, request.getRole());
        }

        return issueTokens(savedUser);
    }

    @Override
    public void logout(String accessToken) {
        if (accessToken != null && !accessToken.isBlank()) {
            try {
                var claims = jwtTokenProvider.parseClaims(accessToken);
                tokenBlacklistService.blacklist(accessToken, claims.getExpiration());
            } catch (Exception e) {
                // Token may already be expired or malformed; blacklisting is best-effort.
                // The client-side state will still be cleared.
            }
        }
    }

    @Override
    public void requestPasswordReset(ForgotPasswordRequest request) {
        Optional<User> userOpt =
                userRepository.findByEmail(request.getEmail().trim().toLowerCase());
        if (userOpt.isEmpty()) {
            return;
        }
        User user = userOpt.get();
        passwordResetTokenRepository.deleteByUserId(user.getId());

        String token = generateSecureToken();
        Instant expiresAt = Instant.now().plusSeconds(resetTokenExpiryHours * 3600L);
        PasswordResetToken resetToken =
                PasswordResetToken.builder()
                        .token(PasswordResetToken.fingerprint(token))
                        .userId(user.getId())
                        .expiresAt(expiresAt)
                        .build();
        passwordResetTokenRepository.save(resetToken);

        passwordResetEmailService.sendPasswordResetEmail(user.getEmail(), token);
    }

    @Override
    public void resetPassword(ResetPasswordRequest request) {
        Instant now = Instant.now();
        String raw = request.getToken().trim();
        // A link mailed before tokens were stored as fingerprints is still in the table as it
        // was sent; it is accepted until it expires.
        PasswordResetToken resetToken =
                passwordResetTokenRepository
                        .findByTokenAndUsedAtIsNullAndExpiresAtAfter(
                                PasswordResetToken.fingerprint(raw), now)
                        .or(
                                () ->
                                        passwordResetTokenRepository
                                                .findByTokenAndUsedAtIsNullAndExpiresAtAfter(
                                                        raw, now))
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "Invalid or expired reset link. Please request a new password reset."));

        User user =
                userRepository
                        .findById(resetToken.getUserId())
                        .orElseThrow(() -> new BusinessException("User not found"));

        if (startingPassword.is(request.getNewPassword())) {
            throw new BusinessException("Choose a password of your own, not the starting one");
        }
        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordSet(true);
        user.setMustChangePassword(false);
        if (user.getStatus() == User.UserStatus.PENDING_VERIFICATION) {
            user.setStatus(User.UserStatus.ACTIVE);
        }
        userRepository.save(user);

        resetToken.setUsedAt(now);
        passwordResetTokenRepository.save(resetToken);
    }

    private static String generateSecureToken() {
        SecureRandom random = new SecureRandom();
        byte[] bytes = new byte[RESET_TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Override
    public void markContactVerified(String phoneNumber, boolean phoneProven, boolean emailProven) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
            return;
        }
        User user =
                UserPhoneLookup.findByPhoneOrEmail(userRepository, phoneNumber)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "User not found for phone number: " + phoneNumber));
        if (applyProof(user, phoneProven, emailProven)) {
            userRepository.save(user);
        }
    }

    /**
     * Marks what a correct one-time code proved and activates a pending account, since either proof
     * shows the person controls a contact on it. Returns whether anything changed.
     */
    private static boolean applyProof(User user, boolean phoneProven, boolean emailProven) {
        boolean changed = false;
        if (phoneProven && !Boolean.TRUE.equals(user.getPhoneVerified())) {
            user.setPhoneVerified(true);
            changed = true;
        }
        if (emailProven && !Boolean.TRUE.equals(user.getEmailVerified())) {
            user.setEmailVerified(true);
            changed = true;
        }
        if ((phoneProven || emailProven)
                && user.getStatus() == User.UserStatus.PENDING_VERIFICATION) {
            user.setStatus(User.UserStatus.ACTIVE);
            changed = true;
        }
        return changed;
    }

    @Override
    public void requestOtpLogin(String phoneNumber, String lang) {
        verificationService.sendOtp(phoneNumber, lang);
    }

    @Override
    public AuthResponse confirmOtpLogin(String phoneNumber, String code) {
        OtpVerification proof = verificationService.verify(phoneNumber, code);
        if (!proof.valid()) {
            throw new BusinessException("Invalid or expired verification code");
        }

        User user =
                UserPhoneLookup.findByPhoneOrEmail(userRepository, phoneNumber)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "No account was found for this phone number or email. Please register."));

        if (user.getStatus() == User.UserStatus.SUSPENDED
                || user.getStatus() == User.UserStatus.INACTIVE) {
            throw new BusinessException("User account is disabled");
        }

        if (applyProof(user, proof.phoneProven(), proof.emailProven())) {
            user = userRepository.save(user);
        }

        List<String> scopes = mapRolesToScopes(user.getRoles());

        List<String> roleNames =
                user.getRoles().stream().map(Enum::name).collect(Collectors.toList());

        UUID organizationId = null;
        Optional<RealEstateAgent> agent = realEstateAgentRepository.findByUserId(user.getId());
        if (agent.isPresent()) {
            organizationId = agent.get().getOrganizationId();
        }

        String accessToken =
                jwtTokenProvider.generateToken(
                        user.getId(), user.getEmail(), scopes, roleNames, organizationId);
        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(3600L) // 1 hour
                .refreshToken(refreshToken)
                .userId(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .scopes(scopes)
                .roles(roleNames)
                .build();
    }
}
