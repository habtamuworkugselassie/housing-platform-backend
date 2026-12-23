package com.housingplatform.identity.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.RealEstateAgent;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.dto.*;
import com.housingplatform.identity.dto.SponsorshipApplicationEvents;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.RealEstateAgentRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.identity.service.OrganizationPrimaryUserProvisioningService;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.identity.service.SponsorshipService;
import com.housingplatform.publicsupport.dto.SupportRagIndexEvents;
import com.housingplatform.publicsupport.rag.SupportRagSourceType;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class SponsorshipServiceImpl implements SponsorshipService {

    private final SponsorshipRepository sponsorshipRepository;
    private final SponsorshipApplicationRepository applicationRepository;
    private final OrganizationRepository organizationRepository;
    private final RealEstateAgentRepository realEstateAgentRepository;
    private final OrganizationService organizationService;
    private final OrganizationPrimaryUserProvisioningService
            organizationPrimaryUserProvisioningService;
    private final ApplicationEventPublisher eventPublisher;

    // ========== Sponsorship Package Management (Admin Only) ==========

    @Override
    @CacheEvict(
            value = {"activeSponsorships", "sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipResponse createSponsorship(CreateSponsorshipRequest request) {
        // Check if name already exists
        if (sponsorshipRepository.findByName(request.getName()).isPresent()) {
            throw new BusinessException("Sponsorship with this name already exists");
        }

        Sponsorship sponsorship =
                Sponsorship.builder()
                        .name(request.getName())
                        .description(request.getDescription())
                        .type(request.getType())
                        .basePrice(request.getBasePrice())
                        .features(request.getFeatures())
                        .status(Sponsorship.SponsorshipStatus.ACTIVE)
                        .notes(request.getNotes())
                        .partnerRole(
                                request.getPartnerRole() != null
                                        ? request.getPartnerRole()
                                        : Sponsorship.PartnerRole.SPONSOR)
                        .visibilityScope(
                                request.getVisibilityScope() != null
                                        ? request.getVisibilityScope()
                                        : Sponsorship.VisibilityScope.BOTH)
                        .contributionMode(
                                request.getContributionMode() != null
                                        ? request.getContributionMode()
                                        : Sponsorship.ContributionMode.CASH)
                        .build();

        Sponsorship saved = sponsorshipRepository.save(sponsorship);
        eventPublisher.publishEvent(
                new SupportRagIndexEvents.RagIndexSponsorshipEvent(saved.getId()));
        return toSponsorshipResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SponsorshipResponse getSponsorshipById(UUID id) {
        Sponsorship sponsorship =
                sponsorshipRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Sponsorship", id));
        return toSponsorshipResponse(sponsorship);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SponsorshipResponse> getAllSponsorships() {
        return sponsorshipRepository.findAll().stream()
                .map(this::toSponsorshipResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "activeSponsorships")
    public List<SponsorshipResponse> getActiveSponsorships() {
        List<Sponsorship> sponsorships =
                sponsorshipRepository.findByStatus(Sponsorship.SponsorshipStatus.ACTIVE);
        return sponsorships.stream().map(this::toSponsorshipResponse).collect(Collectors.toList());
    }

    @Override
    @CacheEvict(
            value = {"activeSponsorships", "sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipResponse updateSponsorship(UUID id, UpdateSponsorshipRequest request) {
        Sponsorship sponsorship =
                sponsorshipRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Sponsorship", id));

        if (request.getName() != null && !request.getName().equals(sponsorship.getName())) {
            if (sponsorshipRepository.findByName(request.getName()).isPresent()) {
                throw new BusinessException("Sponsorship with this name already exists");
            }
            sponsorship.setName(request.getName());
        }

        if (request.getDescription() != null) {
            sponsorship.setDescription(request.getDescription());
        }

        if (request.getType() != null) {
            sponsorship.setType(request.getType());
        }

        if (request.getBasePrice() != null) {
            sponsorship.setBasePrice(request.getBasePrice());
        }

        if (request.getFeatures() != null) {
            sponsorship.setFeatures(request.getFeatures());
        }

        if (request.getStatus() != null) {
            sponsorship.setStatus(request.getStatus());
        }

        if (request.getNotes() != null) {
            sponsorship.setNotes(request.getNotes());
        }

        if (request.getPartnerRole() != null) {
            sponsorship.setPartnerRole(request.getPartnerRole());
        }

        if (request.getVisibilityScope() != null) {
            sponsorship.setVisibilityScope(request.getVisibilityScope());
        }

        if (request.getContributionMode() != null) {
            sponsorship.setContributionMode(request.getContributionMode());
        }

        Sponsorship updated = sponsorshipRepository.save(sponsorship);
        eventPublisher.publishEvent(
                new SupportRagIndexEvents.RagIndexSponsorshipEvent(updated.getId()));
        return toSponsorshipResponse(updated);
    }

    @Override
    @CacheEvict(
            value = {"activeSponsorships", "sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public void deleteSponsorship(UUID id) {
        if (!sponsorshipRepository.existsById(id)) {
            throw new ResourceNotFoundException("Sponsorship", id);
        }
        eventPublisher.publishEvent(
                new SupportRagIndexEvents.RagDeleteRagSourceEvent(
                        SupportRagSourceType.SPONSORSHIP, id));
        sponsorshipRepository.deleteById(id);
    }

    // ========== Sponsorship Application Management ==========

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse applyForSponsorship(
            UUID organizationId, SponsorshipApplicationRequest request) {
        Organization organization =
                organizationRepository
                        .findById(organizationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", organizationId));

        if (organization.getStatus() != Organization.OrganizationStatus.APPROVED) {
            throw new BusinessException(
                    "Only approved organizations can apply for sponsorship; current status is "
                            + organization.getStatus());
        }

        if (applicationRepository.existsByOrganization_IdAndStatus(
                organizationId, SponsorshipApplication.ApplicationStatus.PENDING)) {
            throw new BusinessException(
                    "A pending sponsorship application already exists for this organization");
        }

        Sponsorship sponsorship =
                sponsorshipRepository
                        .findById(request.getSponsorshipId())
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Sponsorship", request.getSponsorshipId()));

        if (sponsorship.getStatus() != Sponsorship.SponsorshipStatus.ACTIVE) {
            throw new BusinessException("Cannot apply for inactive sponsorship");
        }

        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new BusinessException("End date must be after start date");
        }

        LocalDateTime now = LocalDateTime.now();
        if (request.getEndDate().isBefore(now)) {
            throw new BusinessException("End date must be in the future");
        }

        List<SponsorshipApplication> existingApplications =
                applicationRepository.findBySponsorshipIdAndOrganizationIdAndStatus(
                        request.getSponsorshipId(),
                        organizationId,
                        SponsorshipApplication.ApplicationStatus.APPROVED);
        for (SponsorshipApplication existing : existingApplications) {
            if (existing.getStatus() == SponsorshipApplication.ApplicationStatus.APPROVED) {
                boolean overlaps =
                        !(request.getEndDate().isBefore(existing.getStartDate())
                                || request.getStartDate().isAfter(existing.getEndDate()));
                if (overlaps) {
                    throw new BusinessException(
                            "An approved sponsorship application already exists for this date range");
                }
            }
        }

        SponsorshipApplication application =
                SponsorshipApplication.builder()
                        .sponsorship(sponsorship)
                        .organization(organization)
                        .status(SponsorshipApplication.ApplicationStatus.PENDING)
                        .startDate(request.getStartDate())
                        .endDate(request.getEndDate())
                        .notes(request.getNotes())
                        .amount(request.getAmount())
                        .paymentReference(request.getPaymentReference())
                        .organizationWasApprovedBeforeApplication(true)
                        .build();

        SponsorshipApplication saved = applicationRepository.save(application);

        organization.setStatus(Organization.OrganizationStatus.SPONSORSHIP_PENDING);
        organizationRepository.save(organization);
        organizationService.evictListingCachesForOrganization(organizationId);

        return toApplicationResponse(saved);
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse createPendingApplicationForExhibitionInterest(
            UUID organizationId,
            UUID sponsorshipId,
            String registrantMessage,
            String interestType) {
        if (applicationRepository.existsByOrganization_IdAndStatus(
                organizationId, SponsorshipApplication.ApplicationStatus.PENDING)) {
            return applicationRepository
                    .findByOrganizationIdOrderByCreatedAtDesc(organizationId)
                    .stream()
                    .filter(a -> a.getStatus() == SponsorshipApplication.ApplicationStatus.PENDING)
                    .findFirst()
                    .map(this::toApplicationResponse)
                    .orElseThrow(
                            () ->
                                    new BusinessException(
                                            "Pending sponsorship application expected but was not found for organization"));
        }

        Organization organization =
                organizationRepository
                        .findById(organizationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", organizationId));

        Sponsorship sponsorship =
                sponsorshipRepository
                        .findById(sponsorshipId)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Sponsorship", sponsorshipId));

        if (sponsorship.getStatus() != Sponsorship.SponsorshipStatus.ACTIVE) {
            throw new BusinessException("Cannot apply for inactive sponsorship");
        }

        LocalDateTime start = LocalDateTime.now();
        LocalDateTime end = start.plusYears(1);

        String it = interestType != null ? interestType.trim().toLowerCase() : "";
        StringBuilder notes =
                new StringBuilder(
                        "visitor".equals(it)
                                ? "Exhibition visitor interest (default package for admin queue)"
                                : "Exhibition interest registration");
        if (registrantMessage != null && !registrantMessage.trim().isEmpty()) {
            String trimmed = registrantMessage.trim();
            if (trimmed.length() > 800) {
                trimmed = trimmed.substring(0, 800) + "…";
            }
            notes.append(": ").append(trimmed);
        }

        SponsorshipApplication application =
                SponsorshipApplication.builder()
                        .sponsorship(sponsorship)
                        .organization(organization)
                        .status(SponsorshipApplication.ApplicationStatus.PENDING)
                        .startDate(start)
                        .endDate(end)
                        .notes(notes.toString())
                        .amount(sponsorship.getBasePrice())
                        .organizationWasApprovedBeforeApplication(false)
                        .build();

        SponsorshipApplication saved = applicationRepository.save(application);
        organization.setStatus(Organization.OrganizationStatus.SPONSORSHIP_PENDING);
        organizationRepository.save(organization);
        organizationService.evictListingCachesForOrganization(organizationId);
        return toApplicationResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public SponsorshipApplicationResponse getApplicationById(UUID id) {
        SponsorshipApplication application =
                applicationRepository
                        .findById(id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("SponsorshipApplication", id));
        return toApplicationResponse(application);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SponsorshipApplicationResponse> getApplicationsByOrganization(UUID organizationId) {
        return applicationRepository
                .findByOrganizationIdOrderByCreatedAtDesc(organizationId)
                .stream()
                .map(this::toApplicationResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<SponsorshipApplicationResponse> getAllApplications() {
        return applicationRepository.findAll().stream()
                .map(this::toApplicationResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<SponsorshipApplicationResponse> getPendingApplications() {
        return applicationRepository
                .findByStatus(SponsorshipApplication.ApplicationStatus.PENDING)
                .stream()
                .map(this::toApplicationResponse)
                .collect(Collectors.toList());
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse approveApplication(UUID id, String notes) {
        return approveApplicationInternal(id, notes, true);
    }

    @Override
    @Transactional
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse grantFromReservation(
            UUID organizationId, UUID sponsorshipId, String notes) {
        Organization organization =
                organizationRepository
                        .findById(organizationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", organizationId));
        Sponsorship sponsorship =
                sponsorshipRepository
                        .findById(sponsorshipId)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Sponsorship", sponsorshipId));
        LocalDateTime now = LocalDateTime.now();
        List<SponsorshipApplication> existing =
                applicationRepository.findByOrganizationIdOrderByCreatedAtDesc(organizationId);
        for (SponsorshipApplication app : existing) {
            if (app.getStatus() == SponsorshipApplication.ApplicationStatus.APPROVED
                    && app.getSponsorship() != null
                    && sponsorshipId.equals(app.getSponsorship().getId())
                    && app.getEndDate() != null
                    && app.getEndDate().isAfter(now)) {
                if (organization.getStatus() != Organization.OrganizationStatus.APPROVED) {
                    organization.setStatus(Organization.OrganizationStatus.APPROVED);
                    organizationRepository.save(organization);
                    organizationService.evictListingCachesForOrganization(organizationId);
                }
                return toApplicationResponse(app);
            }
        }
        for (SponsorshipApplication app : existing) {
            if (app.getStatus() == SponsorshipApplication.ApplicationStatus.PENDING) {
                app.setStatus(SponsorshipApplication.ApplicationStatus.CANCELLED);
                applicationRepository.save(app);
            }
        }
        SponsorshipApplication application =
                applicationRepository.save(
                        SponsorshipApplication.builder()
                                .sponsorship(sponsorship)
                                .organization(organization)
                                .status(SponsorshipApplication.ApplicationStatus.PENDING)
                                .startDate(now)
                                .endDate(now.plusYears(1))
                                .notes(notes)
                                .amount(sponsorship.getBasePrice())
                                .organizationVerifiedAt(now)
                                .userVerifiedAt(now)
                                .organizationWasApprovedBeforeApplication(
                                        organization.getStatus()
                                                == Organization.OrganizationStatus.APPROVED)
                                .build());
        return approveApplicationInternal(application.getId(), notes, false);
    }

    @Override
    @Transactional
    public SponsorshipApplicationResponse applyFromReservation(
            UUID organizationId, UUID sponsorshipId, String notes, java.math.BigDecimal amount) {
        Organization organization =
                organizationRepository
                        .findById(organizationId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", organizationId));
        Sponsorship sponsorship =
                sponsorshipRepository
                        .findById(sponsorshipId)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("Sponsorship", sponsorshipId));
        LocalDateTime now = LocalDateTime.now();
        List<SponsorshipApplication> existing =
                applicationRepository.findByOrganizationIdOrderByCreatedAtDesc(organizationId);
        for (SponsorshipApplication app : existing) {
            if (app.getStatus() == SponsorshipApplication.ApplicationStatus.APPROVED
                    && app.getSponsorship() != null
                    && sponsorshipId.equals(app.getSponsorship().getId())
                    && app.getEndDate() != null
                    && app.getEndDate().isAfter(now)) {
                return toApplicationResponse(app); // already granted for this package
            }
        }
        for (SponsorshipApplication app : existing) {
            if (app.getStatus() == SponsorshipApplication.ApplicationStatus.PENDING) {
                // The reservation's current package is the one on file.
                app.setSponsorship(sponsorship);
                app.setAmount(amount != null ? amount : sponsorship.getBasePrice());
                if (notes != null) app.setNotes(notes);
                return toApplicationResponse(applicationRepository.save(app));
            }
        }
        SponsorshipApplication application =
                applicationRepository.save(
                        SponsorshipApplication.builder()
                                .sponsorship(sponsorship)
                                .organization(organization)
                                .status(SponsorshipApplication.ApplicationStatus.PENDING)
                                .startDate(now)
                                .endDate(now.plusYears(1))
                                .notes(notes)
                                .amount(amount != null ? amount : sponsorship.getBasePrice())
                                .organizationVerifiedAt(now)
                                .userVerifiedAt(now)
                                .organizationWasApprovedBeforeApplication(
                                        organization.getStatus()
                                                == Organization.OrganizationStatus.APPROVED)
                                .build());
        return toApplicationResponse(application);
    }

    @Override
    @Transactional
    public void cancelPendingFromReservation(UUID organizationId, String notes) {
        for (SponsorshipApplication app :
                applicationRepository.findByOrganizationIdOrderByCreatedAtDesc(organizationId)) {
            if (app.getStatus() == SponsorshipApplication.ApplicationStatus.PENDING) {
                app.setStatus(SponsorshipApplication.ApplicationStatus.CANCELLED);
                if (notes != null) app.setRejectionReason(notes);
                applicationRepository.save(app);
            }
        }
    }

    private SponsorshipApplicationResponse approveApplicationInternal(
            UUID id, String notes, boolean requireVerification) {
        SponsorshipApplication application =
                applicationRepository
                        .findById(id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("SponsorshipApplication", id));

        if (application.getStatus() != SponsorshipApplication.ApplicationStatus.PENDING) {
            throw new BusinessException("Only pending applications can be approved");
        }

        if (requireVerification) {
            if (application.getOrganizationVerifiedAt() == null
                    || application.getUserVerifiedAt() == null) {
                throw new BusinessException(
                        "Organization and user must both be verified before approving this sponsorship");
            }
        }

        Organization org = application.getOrganization();
        org.setStatus(Organization.OrganizationStatus.APPROVED);
        organizationRepository.save(org);

        List<SponsorshipApplication> overlapping =
                applicationRepository
                        .findByOrganizationId(application.getOrganization().getId())
                        .stream()
                        .filter(
                                app ->
                                        app.getStatus()
                                                        == SponsorshipApplication.ApplicationStatus
                                                                .APPROVED
                                                && app.getId() != application.getId())
                        .filter(
                                app -> {
                                    boolean overlaps =
                                            !(application.getEndDate().isBefore(app.getStartDate())
                                                    || application
                                                            .getStartDate()
                                                            .isAfter(app.getEndDate()));
                                    return overlaps;
                                })
                        .collect(Collectors.toList());

        for (SponsorshipApplication overlap : overlapping) {
            overlap.setStatus(SponsorshipApplication.ApplicationStatus.CANCELLED);
            applicationRepository.save(overlap);
            eventPublisher.publishEvent(
                    new SponsorshipApplicationEvents.Withdrawn(overlap.getId()));
        }

        application.setStatus(SponsorshipApplication.ApplicationStatus.APPROVED);
        if (notes != null) {
            application.setNotes(notes);
        }

        SponsorshipApplication saved = applicationRepository.save(application);
        organizationService.evictListingCachesForOrganization(org.getId());
        // Every granted application has a reservation: the paid one it came from, or a
        // complimentary one created now for a package an admin granted directly.
        eventPublisher.publishEvent(new SponsorshipApplicationEvents.Approved(saved.getId()));
        return toApplicationResponse(saved);
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse verifyOrganizationForApplication(UUID id) {
        SponsorshipApplication application =
                applicationRepository
                        .findById(id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("SponsorshipApplication", id));
        if (application.getStatus() != SponsorshipApplication.ApplicationStatus.PENDING) {
            throw new BusinessException("Only pending applications can be verified");
        }
        application.setOrganizationVerifiedAt(LocalDateTime.now());
        SponsorshipApplication saved = applicationRepository.save(application);
        return toApplicationResponse(saved);
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse verifyUserForApplication(
            UUID id, ProvisionOrganizationPrimaryUserRequest provisionRequest) {
        SponsorshipApplication application =
                applicationRepository
                        .findById(id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("SponsorshipApplication", id));
        if (application.getStatus() != SponsorshipApplication.ApplicationStatus.PENDING) {
            throw new BusinessException("Only pending applications can be verified");
        }
        Organization org =
                organizationRepository
                        .findById(application.getOrganization().getId())
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization",
                                                application.getOrganization().getId()));

        java.util.Optional<User> verificationSubject = resolveVerificationUser(org);
        if (verificationSubject.isPresent()) {
            User u = verificationSubject.get();
            if (u.getStatus() == User.UserStatus.PENDING_VERIFICATION) {
                if (provisionRequest == null) {
                    throw new BusinessException(
                            "This organization's primary user is pending activation. Include firstName, lastName, and password in the request body.");
                }
                organizationPrimaryUserProvisioningService.completePendingPrimaryContact(
                        u, provisionRequest);
            }
            application.setUserVerifiedAt(LocalDateTime.now());
            SponsorshipApplication saved = applicationRepository.save(application);
            return toApplicationResponse(saved);
        }

        if (verificationSubjectFromContact(org) == null) {
            throw new BusinessException(
                    "No primary contact, super agent, or organization contact email found for this organization");
        }

        if (provisionRequest == null) {
            throw new BusinessException(
                    "Include firstName, lastName, and password in the request body to create the organization's primary user "
                            + "(login uses the organization contact email from the registration).");
        }

        organizationPrimaryUserProvisioningService.provisionPrimaryContactIfMissing(
                org, provisionRequest, null, null);
        application.setUserVerifiedAt(LocalDateTime.now());
        SponsorshipApplication saved = applicationRepository.save(application);
        organizationService.evictListingCachesForOrganization(org.getId());
        return toApplicationResponse(saved);
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse rejectApplication(UUID id, String reason) {
        SponsorshipApplication application =
                applicationRepository
                        .findById(id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("SponsorshipApplication", id));

        if (application.getStatus() != SponsorshipApplication.ApplicationStatus.PENDING) {
            throw new BusinessException("Only pending applications can be rejected");
        }

        application.setStatus(SponsorshipApplication.ApplicationStatus.REJECTED);
        application.setRejectionReason(reason);
        application.setOrganizationVerifiedAt(null);
        application.setUserVerifiedAt(null);

        Organization org = application.getOrganization();
        restoreOrganizationStatusAfterPendingRemoval(org, application);
        organizationRepository.save(org);

        SponsorshipApplication saved = applicationRepository.save(application);
        organizationService.evictListingCachesForOrganization(org.getId());
        eventPublisher.publishEvent(new SponsorshipApplicationEvents.Withdrawn(saved.getId()));
        return toApplicationResponse(saved);
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public void cancelApplication(UUID id) {
        SponsorshipApplication application =
                applicationRepository
                        .findById(id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("SponsorshipApplication", id));

        if (!UserContext.isAdmin()) {
            UUID userOrgId =
                    UserContext.getCurrentUserOrganizationId()
                            .orElseThrow(
                                    () ->
                                            new BusinessException(
                                                    "Organization context required to cancel sponsorship"));
            if (application.getOrganization() == null
                    || !application.getOrganization().getId().equals(userOrgId)) {
                throw new BusinessException(
                        "You can only cancel your organization's sponsorship application");
            }
        }

        if (application.getStatus() == SponsorshipApplication.ApplicationStatus.APPROVED) {
            UUID orgId = application.getOrganization().getId();
            application.setStatus(SponsorshipApplication.ApplicationStatus.CANCELLED);
            applicationRepository.save(application);
            organizationService.evictListingCachesForOrganization(orgId);
            eventPublisher.publishEvent(
                    new SponsorshipApplicationEvents.Withdrawn(application.getId()));
        } else if (application.getStatus() == SponsorshipApplication.ApplicationStatus.PENDING) {
            application.setStatus(SponsorshipApplication.ApplicationStatus.CANCELLED);
            application.setOrganizationVerifiedAt(null);
            application.setUserVerifiedAt(null);
            Organization org = application.getOrganization();
            restoreOrganizationStatusAfterPendingRemoval(org, application);
            organizationRepository.save(org);
            applicationRepository.save(application);
            organizationService.evictListingCachesForOrganization(org.getId());
            eventPublisher.publishEvent(
                    new SponsorshipApplicationEvents.Withdrawn(application.getId()));
        } else {
            throw new BusinessException("Only approved or pending applications can be cancelled");
        }
    }

    @Override
    @CacheEvict(
            value = {"sponsoredOrganizations", "exclusiveOrganizations"},
            allEntries = true)
    public SponsorshipApplicationResponse assignOrganizationToSponsorship(
            AdminAssignSponsorshipRequest request) {
        java.time.LocalDateTime startDateTime = request.getStartDate().atStartOfDay();
        java.time.LocalDateTime endDateTime = request.getEndDate().atTime(23, 59, 59);
        SponsorshipApplicationRequest appRequest =
                SponsorshipApplicationRequest.builder()
                        .sponsorshipId(request.getSponsorshipId())
                        .startDate(startDateTime)
                        .endDate(endDateTime)
                        .notes(request.getNotes())
                        .amount(request.getAmount())
                        .paymentReference(request.getPaymentReference())
                        .build();
        SponsorshipApplicationResponse application =
                applyForSponsorship(request.getOrganizationId(), appRequest);
        if (Boolean.TRUE.equals(request.getAutoApprove())) {
            application =
                    approveApplicationInternal(application.getId(), request.getNotes(), false);
        }
        return application;
    }

    /** User to verify: primary contact when set; otherwise the organization's super agent. */
    private java.util.Optional<User> resolveVerificationUser(Organization organization) {
        if (organization.getPrimaryContact() != null) {
            return java.util.Optional.of(organization.getPrimaryContact());
        }
        return realEstateAgentRepository
                .findSuperAgentByOrganizationId(organization.getId())
                .map(RealEstateAgent::getUser);
    }

    /**
     * Exhibition (and similar) signups: registrant email/phone on {@link OrganizationContact} when
     * no platform user is linked yet.
     */
    private SponsorshipVerificationUserSummary verificationSubjectFromContact(
            Organization organization) {
        OrganizationContact contact = organization.getContact();
        if (contact == null) {
            return null;
        }
        String email = contact.getEmail();
        if (email == null || email.isBlank()) {
            return null;
        }
        String phone =
                contact.getPhones().stream()
                        .findFirst()
                        .map(OrganizationPhone::getNumber)
                        .filter(n -> n != null && !n.isBlank())
                        .orElse(null);
        return SponsorshipVerificationUserSummary.builder()
                .id(null)
                .email(email.trim())
                .firstName(null)
                .lastName(null)
                .phoneNumber(phone)
                .build();
    }

    private void restoreOrganizationStatusAfterPendingRemoval(
            Organization org, SponsorshipApplication application) {
        if (Boolean.FALSE.equals(application.getOrganizationWasApprovedBeforeApplication())) {
            org.setStatus(Organization.OrganizationStatus.PENDING_APPROVAL);
        } else {
            org.setStatus(Organization.OrganizationStatus.APPROVED);
        }
    }

    // ========== Helper Methods ==========

    private SponsorshipResponse toSponsorshipResponse(Sponsorship sponsorship) {
        return SponsorshipResponse.builder()
                .id(sponsorship.getId())
                .name(sponsorship.getName())
                .description(sponsorship.getDescription())
                .type(sponsorship.getType())
                .basePrice(sponsorship.getBasePrice())
                .features(sponsorship.getFeatures())
                .status(sponsorship.getStatus())
                .notes(sponsorship.getNotes())
                .partnerRole(sponsorship.getPartnerRole())
                .visibilityScope(sponsorship.getVisibilityScope())
                .contributionMode(sponsorship.getContributionMode())
                .createdAt(sponsorship.getCreatedAt())
                .updatedAt(sponsorship.getUpdatedAt())
                .build();
    }

    private SponsorshipApplicationResponse toApplicationResponse(
            SponsorshipApplication application) {
        Organization org = application.getOrganization();
        User verificationSubject = resolveVerificationUser(org).orElse(null);
        SponsorshipVerificationUserSummary verificationUser;
        if (verificationSubject != null) {
            verificationUser =
                    SponsorshipVerificationUserSummary.builder()
                            .id(verificationSubject.getId())
                            .email(verificationSubject.getEmail())
                            .firstName(verificationSubject.getFirstName())
                            .lastName(verificationSubject.getLastName())
                            .phoneNumber(verificationSubject.getPhoneNumber())
                            .build();
        } else {
            verificationUser = verificationSubjectFromContact(org);
        }
        return SponsorshipApplicationResponse.builder()
                .id(application.getId())
                .sponsorshipId(application.getSponsorship().getId())
                .reservationId(application.getReservationId())
                .sponsorshipName(application.getSponsorship().getName())
                .sponsorship(toSponsorshipResponse(application.getSponsorship()))
                .organizationId(org.getId())
                .organizationName(org.getName())
                .organizationStatus(org.getStatus())
                .status(application.getStatus())
                .startDate(application.getStartDate())
                .endDate(application.getEndDate())
                .isActive(application.isActive())
                .notes(application.getNotes())
                .rejectionReason(application.getRejectionReason())
                .amount(application.getAmount())
                .paymentReference(application.getPaymentReference())
                .createdAt(application.getCreatedAt())
                .updatedAt(application.getUpdatedAt())
                .organizationVerifiedAt(application.getOrganizationVerifiedAt())
                .userVerifiedAt(application.getUserVerifiedAt())
                .verificationUser(verificationUser)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "sponsoredOrganizations")
    public List<SponsoredOrganizationResponse> getActiveSponsoredOrganizations() {
        LocalDateTime now = LocalDateTime.now();
        List<SponsorshipApplication> applications =
                applicationRepository.findAllActiveApplications(now);
        return applications.stream()
                .map(
                        app -> {
                            // Exclude suspended organizations (check entity so they never appear on
                            // carousel)
                            Organization orgEntity = app.getOrganization();
                            if (orgEntity == null
                                    || orgEntity.getStatus()
                                            == Organization.OrganizationStatus.SUSPENDED
                                    || orgEntity.getStatus()
                                            == Organization.OrganizationStatus
                                                    .SPONSORSHIP_PENDING) {
                                return null;
                            }
                            OrganizationResponse org =
                                    organizationService.getOrganizationByIdUnrestricted(
                                            orgEntity.getId());
                            String videoUrl = null;
                            String splashImageUrl = null;
                            if (org.getMedia() != null) {
                                videoUrl =
                                        org.getMedia().stream()
                                                .filter(m -> "VIDEO".equals(m.getMediaKind()))
                                                .map(OrganizationMediaItem::getUrl)
                                                .findFirst()
                                                .orElse(null);
                                splashImageUrl =
                                        org.getMedia().stream()
                                                .filter(m -> "IMAGE".equals(m.getMediaKind()))
                                                .map(OrganizationMediaItem::getUrl)
                                                .findFirst()
                                                .orElse(null);
                            }
                            return SponsoredOrganizationResponse.builder()
                                    .id(org.getId())
                                    .name(org.getName())
                                    .sample(org.isSample())
                                    .logoUrl(org.getLogoUrl())
                                    .videoUrl(videoUrl)
                                    .splashImageUrl(splashImageUrl)
                                    .address(org.getAddress())
                                    .city(org.getCity())
                                    .country(org.getCountry())
                                    .sponsorshipType(app.getSponsorship().getType().name())
                                    .basePrice(app.getSponsorship().getBasePrice())
                                    .partnerRole(app.getSponsorship().getPartnerRole().name())
                                    .visibilityScope(
                                            app.getSponsorship().getVisibilityScope().name())
                                    .contributionMode(
                                            app.getSponsorship().getContributionMode().name())
                                    .organizationType(
                                            org.getType() != null ? org.getType().name() : null)
                                    .build();
                        })
                .filter(r -> r != null)
                .sorted(
                        (a, b) -> {
                            java.math.BigDecimal pa =
                                    a.getBasePrice() != null
                                            ? a.getBasePrice()
                                            : java.math.BigDecimal.ZERO;
                            java.math.BigDecimal pb =
                                    b.getBasePrice() != null
                                            ? b.getBasePrice()
                                            : java.math.BigDecimal.ZERO;
                            return pb.compareTo(pa);
                        })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "exclusiveOrganizations")
    public List<SponsoredOrganizationResponse> getExclusiveOrganizations() {
        return getActiveSponsoredOrganizations().stream()
                .filter(
                        r ->
                                r.getSponsorshipType() != null
                                        && "EXCLUSIVE".equals(r.getSponsorshipType().toUpperCase()))
                .collect(Collectors.toList());
    }

    /** The lowest level whose logo is on the opening screen (the owner, 2026-12-23). */
    private static final Sponsorship.SponsorshipType SPLASH_FROM =
            Sponsorship.SponsorshipType.PLATINUM;

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "sponsoredOrganizations", key = "'splash'")
    public List<SponsoredOrganizationResponse> getSplashOrganizations() {
        // The list is already the highest price first; a stable sort keeps that inside a level.
        return getActiveSponsoredOrganizations().stream()
                .filter(r -> splashRank(r) <= SPLASH_FROM.tierRank())
                .sorted(java.util.Comparator.comparingInt(SponsorshipServiceImpl::splashRank))
                .collect(Collectors.toList());
    }

    private static int splashRank(SponsoredOrganizationResponse r) {
        try {
            return Sponsorship.SponsorshipType.valueOf(r.getSponsorshipType()).tierRank();
        } catch (IllegalArgumentException | NullPointerException e) {
            return Integer.MAX_VALUE;
        }
    }
}
