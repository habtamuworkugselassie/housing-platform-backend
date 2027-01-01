package com.housingplatform.identity.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationRoles;
import com.housingplatform.identity.domain.PasswordResetToken;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.CreateOrganizationAccountRequest;
import com.housingplatform.identity.dto.OrganizationAccountResponse;
import com.housingplatform.identity.dto.SetAccountPasswordRequest;
import com.housingplatform.identity.dto.UpdateAccountStatusRequest;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.PasswordResetTokenRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationAccountService;
import com.housingplatform.identity.service.PasswordResetEmailService;
import com.housingplatform.identity.service.UserPhoneLookup;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.util.PhoneNumberNormalizer;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class OrganizationAccountServiceImpl implements OrganizationAccountService {

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final RealEstateAgentRepository realEstateAgentRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final PasswordResetEmailService passwordResetEmailService;

    /** Hours a newly provisioned account's set-password link stays valid. */
    private static final long WELCOME_TOKEN_EXPIRY_HOURS = 72;

    @Override
    @Transactional(readOnly = true)
    public List<OrganizationAccountResponse> getAccounts(UUID organizationId) {
        Organization org = requireOrganization(organizationId);
        UUID primaryId = org.getPrimaryContact() != null ? org.getPrimaryContact().getId() : null;
        return userRepository.findByOrganizationId(organizationId).stream()
                .map(user -> toResponse(user, org, primaryId))
                // Primary contact first, then oldest account first.
                .sorted(
                        Comparator.comparing(OrganizationAccountResponse::getPrimaryContact)
                                .reversed()
                                .thenComparing(
                                        OrganizationAccountResponse::getCreatedAt,
                                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    @Override
    public OrganizationAccountResponse createAccount(
            UUID organizationId, CreateOrganizationAccountRequest request) {
        return createAccount(organizationId, request, true);
    }

    @Override
    @Transactional
    public OrganizationAccountResponse createAccount(
            UUID organizationId, CreateOrganizationAccountRequest request, boolean sendWelcome) {
        Organization org = requireOrganization(organizationId);
        String email =
                request.getEmail() == null || request.getEmail().isBlank()
                        ? null
                        : request.getEmail().trim().toLowerCase();
        if (email == null && normalizePhone(request.getPhoneNumber()) == null) {
            throw new BusinessException(
                    "An account needs an email or a phone number to sign in with");
        }

        if (email != null && userRepository.existsByEmail(email)) {
            throw new BusinessException(
                    "A user with this email already exists. Link that account to the company from User"
                            + " management instead of creating a duplicate.");
        }
        String phone = normalizePhone(request.getPhoneNumber());
        if (phone != null && UserPhoneLookup.exists(userRepository, phone)) {
            throw new BusinessException("Phone number already registered");
        }

        // No primary contact yet means this first account becomes it unless told otherwise.
        boolean makePrimary =
                request.getMakePrimaryContact() != null
                        ? request.getMakePrimaryContact()
                        : org.getPrimaryContact() == null;

        User user =
                User.builder()
                        .email(email)
                        .passwordHash(passwordEncoder.encode(request.getPassword()))
                        .passwordSet(true)
                        .firstName(request.getFirstName().trim())
                        .lastName(request.getLastName().trim())
                        .phoneNumber(phone)
                        .status(User.UserStatus.ACTIVE)
                        .emailVerified(false)
                        .phoneVerified(false)
                        .roles(OrganizationRoles.defaultRolesFor(org.getType()))
                        .organization(org)
                        .build();
        user = userRepository.save(user);

        if (makePrimary) {
            org = promoteToPrimaryContact(org, user);
        } else {
            syncRealEstateAgent(org, user, false);
        }

        if (sendWelcome && email != null) sendWelcomeEmail(user, org);

        log.info(
                "Provisioned account {} for organization {} ({})",
                email,
                org.getName(),
                organizationId);
        return toResponse(user, org, currentPrimaryId(org));
    }

    @Override
    public OrganizationAccountResponse setPassword(
            UUID organizationId, UUID userId, SetAccountPasswordRequest request) {
        Organization org = requireOrganization(organizationId);
        User user = requireAccountOf(org, userId);

        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setPasswordSet(true);
        // A password the operator handed over is usable immediately; a lead account parked in
        // PENDING_VERIFICATION would otherwise still be unable to sign in.
        if (user.getStatus() == User.UserStatus.PENDING_VERIFICATION) {
            user.setStatus(User.UserStatus.ACTIVE);
        }
        user = userRepository.save(user);

        log.info(
                "Password reset for account {} of organization {}",
                user.getEmail(),
                organizationId);
        return toResponse(user, org, currentPrimaryId(org));
    }

    @Override
    public OrganizationAccountResponse setStatus(
            UUID organizationId, UUID userId, UpdateAccountStatusRequest request) {
        Organization org = requireOrganization(organizationId);
        User user = requireAccountOf(org, userId);

        user.setStatus(request.getStatus());
        user = userRepository.save(user);

        // Keep the real-estate agent record in step so a disabled account also stops acting as an
        // agent.
        realEstateAgentRepository
                .findByUserId(user.getId())
                .ifPresent(
                        agent -> {
                            agent.setStatus(
                                    request.getStatus() == User.UserStatus.ACTIVE
                                            ? RealEstateAgent.AgentStatus.ACTIVE
                                            : RealEstateAgent.AgentStatus.INACTIVE);
                            realEstateAgentRepository.save(agent);
                        });

        return toResponse(user, org, currentPrimaryId(org));
    }

    @Override
    public OrganizationAccountResponse makePrimaryContact(UUID organizationId, UUID userId) {
        Organization org = requireOrganization(organizationId);
        User user = requireAccountOf(org, userId);

        if (user.getStatus() != User.UserStatus.ACTIVE) {
            throw new BusinessException("Only an active account can be the primary contact.");
        }

        org = promoteToPrimaryContact(org, user);
        return toResponse(user, org, currentPrimaryId(org));
    }

    @Override
    public void unlinkAccount(UUID organizationId, UUID userId) {
        Organization org = requireOrganization(organizationId);
        User user = requireAccountOf(org, userId);

        if (userId.equals(currentPrimaryId(org))) {
            throw new BusinessException(
                    "This account is the company's primary contact. Promote another account first.");
        }

        realEstateAgentRepository.findByUserId(userId).ifPresent(realEstateAgentRepository::delete);
        user.setOrganization(null);
        userRepository.save(user);
        log.info("Unlinked account {} from organization {}", user.getEmail(), organizationId);
    }

    // --- helpers -------------------------------------------------------------

    private Organization requireOrganization(UUID organizationId) {
        return organizationRepository
                .findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization", organizationId));
    }

    /**
     * Loads a user and asserts it really belongs to this organization, so IDs cannot be crossed.
     */
    private User requireAccountOf(Organization org, UUID userId) {
        User user =
                userRepository
                        .findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (user.getOrganization() == null || !user.getOrganization().getId().equals(org.getId())) {
            throw new BusinessException(
                    "This account does not belong to the selected organization.");
        }
        return user;
    }

    /**
     * Makes {@code user} the organization's primary contact. For a real-estate company that also
     * means the super-agent flag, which only one agent may hold — so the incumbent is demoted
     * first, otherwise a second promotion would leave the company with two super agents.
     */
    private Organization promoteToPrimaryContact(Organization org, User user) {
        if (org.getType() == Organization.OrganizationType.REAL_ESTATE_COMPANY) {
            realEstateAgentRepository
                    .findSuperAgentByOrganizationId(org.getId())
                    .filter(agent -> !user.getId().equals(agent.getUserId()))
                    .ifPresent(
                            agent -> {
                                agent.setIsSuperAgent(false);
                                realEstateAgentRepository.save(agent);
                            });
        }
        syncRealEstateAgent(org, user, true);
        org.setPrimaryContact(user);
        return organizationRepository.save(org);
    }

    private static UUID currentPrimaryId(Organization org) {
        return org.getPrimaryContact() != null ? org.getPrimaryContact().getId() : null;
    }

    private static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        return PhoneNumberNormalizer.canonical(phone);
    }

    /**
     * Real-estate staff need a {@link RealEstateAgent} row to appear in listings and own
     * properties; other organization types do not use agents at all.
     */
    private void syncRealEstateAgent(Organization org, User user, boolean superAgent) {
        if (org.getType() != Organization.OrganizationType.REAL_ESTATE_COMPANY) {
            return;
        }
        Optional<RealEstateAgent> existing = realEstateAgentRepository.findByUserId(user.getId());
        RealEstateAgent agent =
                existing.orElseGet(
                        () ->
                                RealEstateAgent.builder()
                                        .user(user)
                                        .organization(org)
                                        .status(RealEstateAgent.AgentStatus.ACTIVE)
                                        .isSuperAgent(false)
                                        .build());
        agent.setOrganization(org);
        if (superAgent) {
            agent.setIsSuperAgent(true);
        }
        realEstateAgentRepository.save(agent);
    }

    private static OrganizationAccountResponse toResponse(
            User user, Organization org, UUID primaryContactId) {
        return OrganizationAccountResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .phoneNumber(user.getPhoneNumber())
                .status(user.getStatus())
                .roles(user.getRoles())
                .emailVerified(user.getEmailVerified())
                .primaryContact(user.getId().equals(primaryContactId))
                .organizationId(org.getId())
                .organizationName(org.getName())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .createdBy(user.getCreatedBy())
                .updatedBy(user.getUpdatedBy())
                .build();
    }

    /**
     * Emails the new account a link to set their own password, so the operator does not have to
     * share the one they typed. Best-effort: a mail failure must not fail account creation.
     */
    private void sendWelcomeEmail(User user, Organization org) {
        try {
            passwordResetTokenRepository.deleteByUserId(user.getId());
            String token = generateSecureToken();
            Instant expiresAt = Instant.now().plusSeconds(WELCOME_TOKEN_EXPIRY_HOURS * 3600L);
            passwordResetTokenRepository.save(
                    PasswordResetToken.builder()
                            .token(PasswordResetToken.fingerprint(token))
                            .userId(user.getId())
                            .expiresAt(expiresAt)
                            .build());
            passwordResetEmailService.sendAccountWelcomeEmail(
                    user.getEmail(), token, org.getName());
        } catch (Exception e) {
            log.warn("Could not send welcome email to {}: {}", user.getEmail(), e.getMessage());
        }
    }

    private static String generateSecureToken() {
        SecureRandom random = new SecureRandom();
        byte[] bytes = new byte[48];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
