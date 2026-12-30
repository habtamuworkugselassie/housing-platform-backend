package com.housingplatform.identity.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationJoinRequest;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.CompanyJoinRequestEvents;
import com.housingplatform.identity.dto.JoinRequestResponse;
import com.housingplatform.identity.repository.OrganizationJoinRequestRepository;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationJoinRequestService;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class OrganizationJoinRequestServiceImpl implements OrganizationJoinRequestService {

    private final OrganizationJoinRequestRepository joinRequestRepository;
    private final OrganizationRepository organizationRepository;
    private final RealEstateAgentRepository realEstateAgentRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public OrganizationJoinRequest raise(User user, Organization organization, User.UserRole role) {
        if (joinRequestRepository.existsByUserIdAndStatus(
                user.getId(), OrganizationJoinRequest.Status.PENDING)) {
            throw new BusinessException("You already have a pending request to join a company.");
        }
        OrganizationJoinRequest request =
                joinRequestRepository.save(
                        OrganizationJoinRequest.builder()
                                .user(user)
                                .organization(organization)
                                .requestedRole(role)
                                .status(OrganizationJoinRequest.Status.PENDING)
                                .build());

        List<UUID> adminIds = companyAdminUserIds(organization);
        if (adminIds.isEmpty()) {
            // No one in the company can decide yet (e.g. a seeded company with no account): the
            // platform admins decide instead, from their own queue.
            eventPublisher.publishEvent(
                    AdminAlert.about(
                            request,
                            "Join request for a company with no admin",
                            fullName(user)
                                    + " asked to join "
                                    + organization.getName()
                                    + ", which has no admin account to approve it.",
                            "/admin/join-requests"));
            return request;
        }
        eventPublisher.publishEvent(
                new CompanyJoinRequestEvents.Raised(
                        adminIds,
                        request.getId(),
                        organization.getId(),
                        organization.getName(),
                        fullName(user),
                        user.getId()));
        return request;
    }

    @Override
    @Transactional(readOnly = true)
    public List<JoinRequestResponse> listForCompany(UUID organizationId, boolean pendingOnly) {
        Organization org = organizationOf(organizationId);
        requireCompanyAdmin(org, "see this company's join requests");
        List<OrganizationJoinRequest> rows =
                pendingOnly
                        ? joinRequestRepository.findByOrganizationIdAndStatus(
                                organizationId, OrganizationJoinRequest.Status.PENDING)
                        : joinRequestRepository.findByOrganizationId(organizationId);
        return rows.stream().map(JoinRequestResponse::from).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<JoinRequestResponse> listByStatus(OrganizationJoinRequest.Status status) {
        return joinRequestRepository.findByStatusWithDetails(status).stream()
                .map(JoinRequestResponse::from)
                .toList();
    }

    @Override
    public JoinRequestResponse approve(UUID requestId) {
        OrganizationJoinRequest request = pendingRequest(requestId);
        Organization org = request.getOrganization();
        requireCompanyAdmin(org, "approve a join request");

        request.setStatus(OrganizationJoinRequest.Status.APPROVED);
        request.setDecidedByUserId(UserContext.getCurrentUserId());
        request.setDecidedAt(LocalDateTime.now());

        User applicant = request.getUser();
        // The applicant was linked to the company for reading at request time; keep it (defensive).
        applicant.setOrganization(org);
        userRepository.save(applicant);

        // Real-estate members also get an agent record, as a directly-registered agent would.
        if (org.getType() == Organization.OrganizationType.REAL_ESTATE_COMPANY
                && !realEstateAgentRepository.existsByUserId(applicant.getId())) {
            realEstateAgentRepository.save(
                    RealEstateAgent.builder()
                            .user(applicant)
                            .organization(org)
                            .status(RealEstateAgent.AgentStatus.ACTIVE)
                            .isSuperAgent(false)
                            .build());
        }
        log.info("Join request {} approved for company {}", requestId, org.getId());
        return JoinRequestResponse.from(joinRequestRepository.save(request));
    }

    @Override
    public JoinRequestResponse reject(UUID requestId, String note) {
        OrganizationJoinRequest request = pendingRequest(requestId);
        requireCompanyAdmin(request.getOrganization(), "decline a join request");
        request.setStatus(OrganizationJoinRequest.Status.REJECTED);
        request.setDecidedByUserId(UserContext.getCurrentUserId());
        request.setDecidedAt(LocalDateTime.now());
        request.setDecisionNote(note);
        unlinkApplicant(request.getUser());
        log.info("Join request {} declined for company {}", requestId, request.getOrganizationId());
        return JoinRequestResponse.from(joinRequestRepository.save(request));
    }

    @Override
    public void withdraw(UUID requestId) {
        OrganizationJoinRequest request = pendingRequest(requestId);
        UUID currentUserId = UserContext.getCurrentUserId();
        if (!currentUserId.equals(request.getUserId())) {
            throw new BusinessException("You can only withdraw your own join request.");
        }
        request.setStatus(OrganizationJoinRequest.Status.WITHDRAWN);
        request.setDecidedAt(LocalDateTime.now());
        unlinkApplicant(request.getUser());
        joinRequestRepository.save(request);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<JoinRequestResponse> myPendingRequest(UUID userId) {
        return joinRequestRepository
                .findByUserIdAndStatus(userId, OrganizationJoinRequest.Status.PENDING)
                .map(JoinRequestResponse::from);
    }

    private void unlinkApplicant(User applicant) {
        // No longer a member: drop the company link so reads stop too, and give back the buyer role
        // so they can choose a role or another company again (choose-role refuses non-buyers).
        applicant.setOrganization(null);
        // Change the managed collection in place: replacing it may not persist (UserServiceImpl).
        applicant.getRoles().clear();
        applicant.getRoles().add(User.UserRole.BUYER);
        userRepository.save(applicant);
    }

    private OrganizationJoinRequest pendingRequest(UUID requestId) {
        OrganizationJoinRequest request =
                joinRequestRepository
                        .findById(requestId)
                        .orElseThrow(() -> new ResourceNotFoundException("JoinRequest", requestId));
        if (request.getStatus() != OrganizationJoinRequest.Status.PENDING) {
            throw new BusinessException("This join request has already been decided.");
        }
        return request;
    }

    private Organization organizationOf(UUID organizationId) {
        return organizationRepository
                .findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization", organizationId));
    }

    /** The company's own admins: its real-estate super agent and its primary contact. */
    private List<UUID> companyAdminUserIds(Organization org) {
        List<UUID> ids = new ArrayList<>();
        realEstateAgentRepository
                .findSuperAgentByOrganizationId(org.getId())
                .map(RealEstateAgent::getUserId)
                .ifPresent(ids::add);
        if (org.getPrimaryContact() != null && org.getPrimaryContact().getId() != null) {
            ids.add(org.getPrimaryContact().getId());
        }
        return ids;
    }

    private void requireCompanyAdmin(Organization org, String action) {
        if (UserContext.isAdmin()) {
            return;
        }
        UUID userId;
        try {
            userId = UserContext.getCurrentUserId();
        } catch (IllegalStateException e) {
            throw new BusinessException("Only the company's admin can " + action + ".");
        }
        boolean primaryContact =
                org.getPrimaryContact() != null && userId.equals(org.getPrimaryContact().getId());
        boolean superAgent =
                realEstateAgentRepository.isSuperAgentOfOrganization(org.getId(), userId);
        if (!primaryContact && !superAgent) {
            throw new BusinessException("Only the company's admin can " + action + ".");
        }
    }

    private static String fullName(User user) {
        String name =
                ((user.getFirstName() == null ? "" : user.getFirstName())
                                + " "
                                + (user.getLastName() == null ? "" : user.getLastName()))
                        .trim();
        return name.isBlank() ? user.getEmail() : name;
    }
}
