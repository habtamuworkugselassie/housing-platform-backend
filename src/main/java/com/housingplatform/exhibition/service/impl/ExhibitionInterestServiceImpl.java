package com.housingplatform.exhibition.service.impl;

import com.housingplatform.exhibition.domain.ExhibitionInterest;
import com.housingplatform.exhibition.dto.ExhibitionInterestRequest;
import com.housingplatform.exhibition.dto.ExhibitionInterestResponse;
import com.housingplatform.exhibition.repository.ExhibitionInterestRepository;
import com.housingplatform.exhibition.service.ExhibitionInterestMailService;
import com.housingplatform.exhibition.service.ExhibitionInterestService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.Sponsorship;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.identity.service.OrganizationPrimaryUserProvisioningService;
import com.housingplatform.identity.service.SponsorshipService;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.mail.MailLocale;
import com.housingplatform.visitor.service.VisitorService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class ExhibitionInterestServiceImpl implements ExhibitionInterestService {

    private final ExhibitionInterestRepository repository;
    private final OrganizationRepository organizationRepository;
    private final SponsorshipRepository sponsorshipRepository;
    private final SponsorshipService sponsorshipService;
    private final UserRepository userRepository;
    private final OrganizationPrimaryUserProvisioningService primaryUserProvisioningService;
    private final ExhibitionInterestMailService mailService;
    private final VisitorService visitorService;
    private final ApplicationEventPublisher events;

    @Override
    @Transactional
    public ExhibitionInterestResponse register(ExhibitionInterestRequest request) {
        String interestType = request.getInterestType().trim().toLowerCase();
        validatePartnerInterest(request, interestType);
        Sponsorship sponsorship =
                resolveSponsorshipForInterest(interestType, request.getSponsorshipId());

        String email = request.getEmail().trim().toLowerCase();
        Organization chosen =
                request.getOrganizationId() == null
                        ? null
                        : organizationRepository
                                .findById(request.getOrganizationId())
                                .orElseThrow(
                                        () ->
                                                new BusinessException(
                                                        "That organization no longer exists"));
        userRepository
                .findByEmail(email)
                .ifPresent(
                        u -> {
                            if (u.getOrganization() != null
                                    && (chosen == null
                                            || !u.getOrganization()
                                                    .getId()
                                                    .equals(chosen.getId()))) {
                                throw new BusinessException(
                                        "An account with this email already exists. Please sign in or use a different email to register.");
                            }
                        });
        String company = request.getCompany() != null ? request.getCompany().trim() : null;
        String phoneNumber =
                request.getPhoneNumber() != null ? request.getPhoneNumber().trim() : null;
        String orgName =
                (company != null && !company.isEmpty()) ? company : ("Exhibition: " + email);

        Organization organization =
                chosen != null
                        ? chosen
                        : Organization.builder()
                                .name(orgName)
                                .type(
                                        Organization.OrganizationType.fromValue(
                                                request.getOrganizationType()))
                                .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                                .description(
                                        request.getMessage() != null
                                                        && !request.getMessage().trim().isEmpty()
                                                ? request.getMessage().trim()
                                                : null)
                                .build();
        if (chosen == null) {
            OrganizationContact contact =
                    OrganizationContact.builder().organization(organization).email(email).build();
            organization.setContact(contact);
            contact.getPhones()
                    .add(
                            OrganizationPhone.builder()
                                    .contact(contact)
                                    .countryCode("+251")
                                    .number(phoneNumber != null ? phoneNumber : "")
                                    .displayOrder(0)
                                    .build());
            organization = organizationRepository.save(organization);
        }

        primaryUserProvisioningService.linkExhibitionLeadUser(organization, email, phoneNumber);

        ExhibitionInterest entity =
                ExhibitionInterest.builder()
                        .email(email)
                        .phoneNumber(phoneNumber)
                        .interestType(interestType)
                        .partnerRole(
                                "partner".equals(interestType) ? request.getPartnerRole() : null)
                        .visibilityScope(
                                "partner".equals(interestType)
                                        ? request.getVisibilityScope()
                                        : null)
                        .contributionMode(
                                "partner".equals(interestType)
                                        ? request.getContributionMode()
                                        : null)
                        .company(company)
                        .message(request.getMessage() != null ? request.getMessage().trim() : null)
                        .organization(organization)
                        .sponsorship(sponsorship)
                        .locale(MailLocale.normalize(request.getLocale()))
                        .build();
        entity = repository.save(entity);
        events.publishEvent(
                AdminAlert.about(
                        entity,
                        "New Expo interest",
                        organization.getName()
                                + " sent the Expo form as "
                                + interestType
                                + (chosen == null
                                        ? ". The organization is new and waits for approval."
                                        : "."),
                        "/admin/exhibition-interests"));

        UUID sponsorshipIdForPendingApplication = sponsorship != null ? sponsorship.getId() : null;

        if (sponsorshipIdForPendingApplication != null) {
            organizationRepository.flush();
            sponsorshipService.createPendingApplicationForExhibitionInterest(
                    organization.getId(),
                    sponsorshipIdForPendingApplication,
                    request.getMessage(),
                    interestType);
        }

        // A visitor lead is also an expo visitor: give them their QR badge and list them with the
        // other pre-registrations (same email keeps the same code).
        if ("visitor".equals(interestType)) {
            try {
                visitorService.registerFromLead(entity);
            } catch (RuntimeException e) {
                log.warn("Visitor badge for lead {} not created: {}", email, e.getMessage());
            }
        }

        // Mail only once the registration is committed, so a rollback never produces a receipt.
        final ExhibitionInterest saved = entity;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            mailService.sendInterestEmails(saved);
                        }
                    });
        } else {
            mailService.sendInterestEmails(saved);
        }

        return toResponse(entity);
    }

    private Sponsorship resolveSponsorshipForInterest(String interestType, UUID sponsorshipId) {
        if ("visitor".equals(interestType)) {
            if (sponsorshipId != null) {
                throw new BusinessException(
                        "Sponsorship package may only be set for exhibitor or partner interest");
            }
            return null;
        }
        if ("exhibitor".equals(interestType) && sponsorshipId == null) {
            throw new BusinessException(
                    "Please select a sponsorship package you are interested in");
        }
        if (sponsorshipId == null) {
            return null;
        }
        Sponsorship s =
                sponsorshipRepository
                        .findById(sponsorshipId)
                        .orElseThrow(() -> new BusinessException("Unknown sponsorship package"));
        if (s.getStatus() != Sponsorship.SponsorshipStatus.ACTIVE) {
            throw new BusinessException("That sponsorship package is not available for selection");
        }
        return s;
    }

    private static void validatePartnerInterest(
            ExhibitionInterestRequest request, String interestType) {
        if (!"partner".equals(interestType)) {
            return;
        }
        if (request.getPartnerRole() == null) {
            throw new BusinessException("Please select the partnership role you are interested in");
        }
        if (request.getVisibilityScope() == null) {
            throw new BusinessException("Please select where the partnership should be visible");
        }
        if (request.getContributionMode() == null) {
            throw new BusinessException("Please select the proposed contribution type");
        }
    }

    private static ExhibitionInterestResponse toResponse(ExhibitionInterest e) {
        java.util.UUID sid = e.getSponsorship() != null ? e.getSponsorship().getId() : null;
        String sname = e.getSponsorship() != null ? e.getSponsorship().getName() : null;
        return ExhibitionInterestResponse.builder()
                .id(e.getId())
                .email(e.getEmail())
                .phoneNumber(e.getPhoneNumber())
                .interestType(e.getInterestType())
                .partnerRole(e.getPartnerRole() != null ? e.getPartnerRole().name() : null)
                .visibilityScope(
                        e.getVisibilityScope() != null ? e.getVisibilityScope().name() : null)
                .contributionMode(
                        e.getContributionMode() != null ? e.getContributionMode().name() : null)
                .company(e.getCompany())
                .message(e.getMessage())
                .organizationId(e.getOrganization() != null ? e.getOrganization().getId() : null)
                .sponsorshipId(sid)
                .sponsorshipPackageName(sname)
                .build();
    }
}
