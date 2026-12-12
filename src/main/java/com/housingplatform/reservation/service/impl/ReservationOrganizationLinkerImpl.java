package com.housingplatform.reservation.service.impl;

import com.housingplatform.exhibition.domain.ExhibitionInterest;
import com.housingplatform.exhibition.repository.ExhibitionInterestRepository;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.reservation.domain.SponsorshipReservation;
import com.housingplatform.reservation.repository.SponsorshipReservationRepository;
import com.housingplatform.reservation.service.ReservationOrganizationLinker;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link ReservationOrganizationLinker}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReservationOrganizationLinkerImpl implements ReservationOrganizationLinker {

    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final SponsorshipReservationRepository reservations;
    private final ExhibitionInterestRepository interests;

    @Override
    @Transactional
    public Organization link(SponsorshipReservation r, UUID chosenOrganizationId) {
        Organization org =
                chosenOrganizationId != null
                        ? organizations
                                .findById(chosenOrganizationId)
                                .orElseThrow(
                                        () ->
                                                new ResourceNotFoundException(
                                                        "Organization", chosenOrganizationId))
                        : findOrCreate(r);
        if (!usable(org)) {
            // A reservation request reopens the file: the profile goes back to pending so the team
            // reviews it again alongside the reservation instead of the form being refused.
            org.setStatus(Organization.OrganizationStatus.PENDING_APPROVAL);
            org = organizations.save(org);
        }
        r.setOrganization(org);
        return org;
    }

    private boolean usable(Organization o) {
        return o.getStatus() != Organization.OrganizationStatus.SUSPENDED
                && o.getStatus() != Organization.OrganizationStatus.REJECTED;
    }

    /**
     * Every reservation is also a lead: reuse the organization's (or contact's) latest interest
     * registration, else record one so the Leads page stays the complete contact list.
     */
    @Override
    @Transactional
    public ExhibitionInterest linkLead(SponsorshipReservation r) {
        if (r.getInterest() != null) return r.getInterest();
        Organization org = r.getOrganization();
        Optional<ExhibitionInterest> existing =
                org != null
                        ? interests.findFirstByOrganizationIdOrderByCreatedAtDesc(org.getId())
                        : Optional.empty();
        if (existing.isEmpty()) {
            existing =
                    interests.findFirstByEmailIgnoreCaseOrderByCreatedAtDesc(r.getEmail().trim());
        }
        ExhibitionInterest lead =
                existing.orElseGet(
                        () -> {
                            boolean partner =
                                    r.getSponsorship() != null
                                            && r.getSponsorship().getPartnerRole()
                                                    == com.housingplatform.identity.domain
                                                            .Sponsorship.PartnerRole.MEDIA_PARTNER;
                            return interests.save(
                                    ExhibitionInterest.builder()
                                            .email(r.getEmail().trim().toLowerCase())
                                            .phoneNumber(r.getPhone())
                                            .interestType(partner ? "partner" : "exhibitor")
                                            .partnerRole(
                                                    partner
                                                            ? r.getSponsorship().getPartnerRole()
                                                            : null)
                                            .visibilityScope(
                                                    partner
                                                            ? r.getSponsorship()
                                                                    .getVisibilityScope()
                                                            : null)
                                            .contributionMode(
                                                    partner
                                                            ? r.getSponsorship()
                                                                    .getContributionMode()
                                                            : null)
                                            .company(r.getCompany())
                                            .message(
                                                    "Reserved "
                                                            + r.getReference()
                                                            + " ("
                                                            + r.getPackageName()
                                                            + ")")
                                            .organization(org)
                                            .sponsorship(r.getSponsorship())
                                            .locale(r.getLocale())
                                            .build());
                        });
        if (lead.getOrganization() == null && org != null) {
            lead.setOrganization(org);
            interests.save(lead);
        }
        r.setInterest(lead);
        return lead;
    }

    /** Links a lead to every reservation that still has none; returns how many were linked. */
    @Override
    @Transactional
    public int linkAllMissingLeads() {
        int n = 0;
        for (SponsorshipReservation r : reservations.findByInterestIsNull()) {
            try {
                linkLead(r);
                reservations.save(r);
                n++;
            } catch (RuntimeException e) {
                log.warn("Reservation {} lead not linked: {}", r.getReference(), e.getMessage());
            }
        }
        return n;
    }

    /** Links every reservation that still has no organization; returns how many were linked. */
    @Override
    @Transactional
    public int linkAllMissing() {
        int n = 0;
        for (SponsorshipReservation r : reservations.findByOrganizationIsNull()) {
            try {
                link(r, null);
                reservations.save(r);
                n++;
            } catch (RuntimeException e) {
                log.warn(
                        "Reservation {} could not be linked: {}", r.getReference(), e.getMessage());
            }
        }
        return n;
    }

    @Override
    public Organization findOrCreate(SponsorshipReservation r) {
        String email = r.getEmail().trim().toLowerCase();
        // Rejected or suspended profiles match too; link() reopens them as pending.
        Optional<Organization> byUser =
                users.findByEmail(email).map(User::getOrganization).filter(o -> o != null);
        if (byUser.isPresent()) return byUser.get();
        List<Organization> byContact = organizations.findByContactEmail(email);
        if (!byContact.isEmpty()) return byContact.get(0);
        List<Organization> byName = organizations.findByNameIgnoreCase(r.getCompany().trim());
        if (!byName.isEmpty()) return byName.get(0);

        Organization org =
                Organization.builder()
                        .name(r.getCompany().trim())
                        .type(Organization.OrganizationType.SUPPLIER)
                        .status(Organization.OrganizationStatus.PENDING_APPROVAL)
                        .tinNumber(r.getTin())
                        .country("Ethiopia")
                        .build();
        OrganizationContact contact =
                OrganizationContact.builder().organization(org).email(email).build();
        org.setContact(contact);
        if (r.getPhone() != null && !r.getPhone().isBlank()) {
            contact.getPhones()
                    .add(
                            OrganizationPhone.builder()
                                    .contact(contact)
                                    .countryCode("+251")
                                    .number(r.getPhone().trim())
                                    .displayOrder(0)
                                    .build());
        }
        Organization saved = organizations.save(org);
        log.info("Organization {} created from reservation {}", saved.getId(), r.getReference());
        return saved;
    }
}
