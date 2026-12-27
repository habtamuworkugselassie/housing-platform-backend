package com.housingplatform.property.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.OrganizationContact;
import com.housingplatform.identity.domain.OrganizationPhone;
import com.housingplatform.identity.domain.SponsorshipApplication;
import com.housingplatform.identity.dto.AgentResponse;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.identity.service.OrganizationPublicVisibility;
import com.housingplatform.identity.service.RealEstateAgentService;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.media.repository.MediaAttachmentRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.dto.FirstPropertyMediaResponse;
import com.housingplatform.property.dto.PropertyRequest;
import com.housingplatform.property.dto.PropertyResponse;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.property.service.PropertyMapper;
import com.housingplatform.property.service.PropertyService;
import com.housingplatform.publicsupport.dto.SupportRagIndexEvents;
import com.housingplatform.publicsupport.rag.SupportRagSourceType;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class PropertyServiceImpl implements PropertyService {

    private final PropertyRepository propertyRepository;
    private final BuildingRepository buildingRepository;
    private final PropertyMapper propertyMapper;
    private final RealEstateAgentService agentService;
    private final OrganizationRepository organizationRepository;
    private final SponsorshipApplicationRepository sponsorshipApplicationRepository;
    private final MediaAttachmentRepository mediaAttachmentRepository;
    private final MediaStorageService mediaStorageService;
    private final ApplicationEventPublisher eventPublisher;
    private final com.housingplatform.purchase.repository.PropertyPurchaseOrderRepository
            purchaseOrderRepository;

    private static final long MAX_FILE_SIZE = 100 * 1024 * 1024; // 100MB

    // Lists are cached too (a company's available properties, search results). Every change to a
    // property clears them, or a new price, photo or listing stays invisible until they expire.
    @Override
    @CacheEvict(
            value = {"availablePropertiesByOrg", "propertiesSearch"},
            allEntries = true)
    public PropertyResponse createProperty(PropertyRequest request, UUID agentId) {
        // Validate required fields for create operation
        if (request.getRealEstateCompanyId() == null) {
            throw new BusinessException("Real estate company ID is required");
        }
        if (request.getCategory() == null) {
            throw new BusinessException("Category is required");
        }
        if (request.getConstructionStatus() == null) {
            throw new BusinessException("Construction status is required");
        }

        // Validate agent can manage properties for this company (skip if admin)
        if (agentId != null && !UserContext.isAdmin()) {
            agentService.validateAgentCanManageProperty(agentId, request.getRealEstateCompanyId());
        }

        Property property = propertyMapper.toEntity(request);

        property.setAgentId(agentId);
        applyListingRules(property);
        property.setStatus(Property.PropertyStatus.AVAILABLE);
        property.setVerificationStatus(Property.VerificationStatus.PENDING);

        // Set building relationship if provided
        if (request.getBuildingId() != null) {
            Building building =
                    buildingRepository
                            .findById(request.getBuildingId())
                            .orElseThrow(
                                    () ->
                                            new ResourceNotFoundException(
                                                    "Building", request.getBuildingId()));
            property.setBuilding(building);
            property.setUnitNumber(request.getUnitNumber());
        }

        Property saved = propertyRepository.save(property);
        PropertyResponse response = propertyMapper.toResponseWithImages(saved);
        enrichSingleResponse(response, saved);
        eventPublisher.publishEvent(new SupportRagIndexEvents.RagIndexPropertyEvent(saved.getId()));
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "properties", key = "#id")
    public PropertyResponse getPropertyById(UUID id) {
        Property property =
                propertyRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Property", id));

        PropertyResponse response = propertyMapper.toResponseWithImages(property);

        // Enrich with sponsorship info
        if (property.getRealEstateCompanyId() != null) {
            // Fetch organization
            Organization org =
                    organizationRepository.findById(property.getRealEstateCompanyId()).orElse(null);
            Map<UUID, Organization> organizationsMap =
                    org != null
                            ? java.util.Map.of(org.getId(), org)
                            : java.util.Collections.emptyMap();

            // Fetch active sponsorship application for this organization
            List<SponsorshipApplication> activeApplications =
                    sponsorshipApplicationRepository
                            .findAllActiveApplications(java.time.LocalDateTime.now())
                            .stream()
                            .filter(
                                    app ->
                                            app.getOrganization()
                                                    .getId()
                                                    .equals(property.getRealEstateCompanyId()))
                            .collect(Collectors.toList());

            Map<UUID, SponsorshipApplication> applicationMap =
                    activeApplications.stream()
                            .collect(
                                    Collectors.toMap(
                                            app -> app.getOrganization().getId(),
                                            Function.identity(),
                                            PropertyServiceImpl::pickHigherSponsorshipTier));

            enrichWithSponsorshipInfo(response, property, organizationsMap, applicationMap);
        }

        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PropertyResponse> getAllProperties(
            String status,
            String city,
            String type,
            com.housingplatform.property.dto.PropertyBrowseFilter filter,
            Pageable pageable,
            boolean publicOnly) {
        Specification<Property> spec = Specification.where(null);
        if (filter == null) {
            filter = com.housingplatform.property.dto.PropertyBrowseFilter.NONE;
        }

        // For public access, only show AVAILABLE properties (ignore status parameter
        // for security)
        // For authenticated users, respect the status parameter
        if (publicOnly) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.equal(
                                            root.get("status"), Property.PropertyStatus.AVAILABLE));
        } else if (status != null && !status.trim().isEmpty()) {
            try {
                Property.PropertyStatus statusEnum =
                        Property.PropertyStatus.valueOf(status.toUpperCase());
                spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), statusEnum));
            } catch (IllegalArgumentException e) {
                // Invalid status value, ignore it
            }
        }

        if (city != null) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.equal(cb.lower(root.get("city")), city.toLowerCase()));
        }

        if (type != null && !type.trim().isEmpty()) {
            try {
                Property.PropertyType typeEnum =
                        Property.PropertyType.valueOf(type.trim().toUpperCase());
                spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), typeEnum));
            } catch (IllegalArgumentException e) {
                // Invalid type value, ignore it
            }
        }

        // A visitor's narrowing (price, rooms, area, sale/rental), applied in the database so the
        // page and the total count cover the whole catalogue, not only the rows already loaded.
        if (filter.category() != null && !filter.category().trim().isEmpty()) {
            try {
                Property.PropertyCategory categoryEnum =
                        Property.PropertyCategory.valueOf(filter.category().trim().toUpperCase());
                spec = spec.and((root, query, cb) -> cb.equal(root.get("category"), categoryEnum));
            } catch (IllegalArgumentException e) {
                // Invalid category value, ignore it
            }
        }
        if (filter.minPrice() != null) {
            final java.math.BigDecimal min = filter.minPrice();
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.greaterThanOrEqualTo(root.get("priceETB"), min));
        }
        if (filter.maxPrice() != null) {
            final java.math.BigDecimal max = filter.maxPrice();
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("priceETB"), max));
        }
        if (filter.minBedrooms() != null) {
            final Integer beds = filter.minBedrooms();
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.greaterThanOrEqualTo(root.get("bedrooms"), beds));
        }
        if (filter.minBathrooms() != null) {
            final Integer baths = filter.minBathrooms();
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.greaterThanOrEqualTo(root.get("bathrooms"), baths));
        }
        if (filter.minArea() != null) {
            final Double minArea = filter.minArea();
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.greaterThanOrEqualTo(root.get("area"), minArea));
        }
        if (filter.maxArea() != null) {
            final Double maxArea = filter.maxArea();
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("area"), maxArea));
        }

        // Get all properties matching the criteria
        List<Property> allProperties = propertyRepository.findAll(spec);

        // Fetch all organizations for company name (optimized: single query instead of
        // N+1)
        Set<UUID> organizationIds =
                allProperties.stream()
                        .map(Property::getRealEstateCompanyId)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet());

        Map<UUID, Organization> organizationsMap =
                organizationIds.isEmpty()
                        ? java.util.Collections.emptyMap()
                        : organizationRepository.findAllById(organizationIds).stream()
                                .collect(
                                        Collectors.toMap(Organization::getId, Function.identity()));

        // For public access, only list properties for organizations visible on the marketplace
        if (publicOnly && !organizationsMap.isEmpty()) {
            allProperties =
                    allProperties.stream()
                            .filter(
                                    p -> {
                                        Organization org =
                                                organizationsMap.get(p.getRealEstateCompanyId());
                                        return org == null
                                                || OrganizationPublicVisibility.isPubliclyListed(
                                                        org);
                                    })
                            .collect(Collectors.toList());
        }

        // Fetch all active sponsorship applications
        List<SponsorshipApplication> activeApplications =
                sponsorshipApplicationRepository.findAllActiveApplications(
                        java.time.LocalDateTime.now());
        Map<UUID, SponsorshipApplication> applicationMap =
                activeApplications.stream()
                        .collect(
                                Collectors.toMap(
                                        app -> app.getOrganization().getId(),
                                        Function.identity(),
                                        PropertyServiceImpl::pickHigherSponsorshipTier));

        // Sort by sponsorship tier (EXCLUSIVE best, then PLATINUM, GOLD, SILVER, SPECIAL), then
        // date
        List<Property> sortedProperties =
                allProperties.stream()
                        .sorted(
                                Comparator.comparing(
                                                (Property p) -> {
                                                    SponsorshipApplication application =
                                                            applicationMap.get(
                                                                    p.getRealEstateCompanyId());
                                                    if (application != null
                                                            && application.isActive()) {
                                                        return application
                                                                .getSponsorship()
                                                                .getType()
                                                                .tierRank();
                                                    }
                                                    return 100;
                                                })
                                        .thenComparing(
                                                Property::getCreatedAt, Comparator.reverseOrder()))
                        .collect(Collectors.toList());

        // Apply pagination manually
        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), sortedProperties.size());
        List<Property> pagedProperties = sortedProperties.subList(start, end);

        // Map to response and enrich with sponsorship info
        List<PropertyResponse> responses =
                withSponsorship(pagedProperties, organizationsMap, applicationMap);

        return new org.springframework.data.domain.PageImpl<>(
                responses, pageable, sortedProperties.size());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PropertyResponse> getPropertiesTable(Map<String, String> params) {
        Specification<Property> spec =
                com.housingplatform.shared.repository.TableQuery.where(Property.class, params);
        Page<Property> page =
                propertyRepository.findAll(
                        spec,
                        com.housingplatform.shared.repository.TableQuery.page(
                                Property.class,
                                params,
                                org.springframework.data.domain.Sort.by(
                                        org.springframework.data.domain.Sort.Direction.DESC,
                                        "createdAt")));
        Set<UUID> organizationIds =
                page.getContent().stream()
                        .map(Property::getRealEstateCompanyId)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<UUID, Organization> organizationsMap =
                organizationIds.isEmpty()
                        ? java.util.Collections.emptyMap()
                        : organizationRepository.findAllById(organizationIds).stream()
                                .collect(
                                        Collectors.toMap(Organization::getId, Function.identity()));
        Map<UUID, SponsorshipApplication> applicationMap =
                sponsorshipApplicationRepository
                        .findAllActiveApplications(java.time.LocalDateTime.now())
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        app -> app.getOrganization().getId(),
                                        Function.identity(),
                                        PropertyServiceImpl::pickHigherSponsorshipTier));
        List<PropertyResponse> responses =
                withSponsorship(page.getContent(), organizationsMap, applicationMap);
        return com.housingplatform.shared.repository.TableQuery.describe(
                new org.springframework.data.domain.PageImpl<>(
                        responses, page.getPageable(), page.getTotalElements()),
                Property.class);
    }

    /**
     * The responses of a list of properties, mapped together (their review figures and tour flags
     * in two queries), each with its company and sponsorship.
     */
    private List<PropertyResponse> withSponsorship(
            List<Property> properties,
            Map<UUID, Organization> organizationsMap,
            Map<UUID, SponsorshipApplication> applicationMap) {
        List<PropertyResponse> responses =
                new java.util.ArrayList<>(propertyMapper.toResponsesWithImages(properties));
        for (int i = 0; i < responses.size(); i++) {
            enrichWithSponsorshipInfo(
                    responses.get(i), properties.get(i), organizationsMap, applicationMap);
        }
        return responses;
    }

    private void enrichWithSponsorshipInfo(
            PropertyResponse response,
            Property property,
            Map<UUID, Organization> organizationsMap,
            Map<UUID, SponsorshipApplication> applicationMap) {
        if (property.getRealEstateCompanyId() != null) {
            Organization org = organizationsMap.get(property.getRealEstateCompanyId());
            if (org != null) {
                response.setRealEstateCompanyName(org.getName());
                response.setRealEstateCompanySample(org.isSample());
                Organization.VerificationLevel level = org.getVerificationLevel();
                response.setRealEstateCompanyVerified(level == Organization.VerificationLevel.FULL);
                response.setRealEstateCompanyVerificationLevel(level != null ? level.name() : null);
                OrganizationContact contact = org.getContact();
                if (contact != null) {
                    response.setRealEstateCompanyTelegramUrl(contact.getTelegramUrl());
                }
                if (contact != null
                        && contact.getPhones() != null
                        && !contact.getPhones().isEmpty()) {
                    contact.getPhones().stream()
                            .min(Comparator.comparing(OrganizationPhone::getDisplayOrder))
                            .ifPresent(
                                    p ->
                                            response.setRealEstateCompanyPhone(
                                                    (p.getCountryCode() != null
                                                                            ? p.getCountryCode()
                                                                            : "")
                                                                    .trim()
                                                            + (p.getNumber() != null
                                                                    ? " " + p.getNumber().trim()
                                                                    : "")));
                }
            }

            SponsorshipApplication application =
                    applicationMap.get(property.getRealEstateCompanyId());
            if (application != null && application.isActive()) {
                response.setIsSponsored(true);
                response.setSponsorshipType(application.getSponsorship().getType().name());
            } else {
                response.setIsSponsored(false);
            }
        }
    }

    /**
     * Enriches a single property response with org verification and sponsorship (e.g. after
     * create/update).
     */
    private void enrichSingleResponse(PropertyResponse response, Property property) {
        if (property.getRealEstateCompanyId() == null) {
            return;
        }
        Organization org =
                organizationRepository.findById(property.getRealEstateCompanyId()).orElse(null);
        Map<UUID, Organization> organizationsMap =
                org != null ? java.util.Map.of(org.getId(), org) : java.util.Collections.emptyMap();
        List<SponsorshipApplication> activeApplications =
                sponsorshipApplicationRepository
                        .findAllActiveApplications(java.time.LocalDateTime.now())
                        .stream()
                        .filter(
                                app ->
                                        app.getOrganization()
                                                .getId()
                                                .equals(property.getRealEstateCompanyId()))
                        .collect(Collectors.toList());
        Map<UUID, SponsorshipApplication> applicationMap =
                activeApplications.stream()
                        .collect(
                                Collectors.toMap(
                                        app -> app.getOrganization().getId(),
                                        Function.identity(),
                                        (a, b) -> a));
        enrichWithSponsorshipInfo(response, property, organizationsMap, applicationMap);
    }

    /** What a listing's verification rests on, as one text to compare before and after an edit. */
    private static String identityOf(Property p) {
        return String.join(
                "|",
                String.valueOf(p.getAddress()),
                String.valueOf(p.getCity()),
                String.valueOf(p.getUnitNumber()),
                String.valueOf(p.getBuilding() != null ? p.getBuilding().getId() : null),
                String.valueOf(p.getRealEstateCompanyId()),
                String.valueOf(p.getAgentId()));
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#id"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyResponse updateProperty(UUID id, PropertyRequest request, UUID agentId) {
        Property property =
                propertyRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Property", id));

        // Validate agent can manage this property (skip if admin)
        if (agentId != null && !UserContext.isAdmin()) {
            AgentResponse agent = agentService.getAgentById(agentId);

            // Check if agent is super agent of the organization that owns the property
            boolean isSuperAgent =
                    Boolean.TRUE.equals(agent.getIsSuperAgent())
                            && sameCompany(
                                    agent.getOrganizationId(), property.getRealEstateCompanyId());

            // Allow if: agent owns the property OR agent is super agent of the organization
            if (!managesProperty(property, agentId, agent.getOrganizationId()) && !isSuperAgent) {
                throw new BusinessException(
                        "Agent can only update properties they manage or if they are super agent of the organization");
            }

            // Validate the property belongs to the agent's organization
            if (!sameCompany(agent.getOrganizationId(), property.getRealEstateCompanyId())) {
                throw new BusinessException("Property does not belong to your organization");
            }

            // Only validate agent can manage property if not super agent (super agents can
            // manage all org
            // properties)
            if (!isSuperAgent && request.getRealEstateCompanyId() != null) {
                agentService.validateAgentCanManageProperty(
                        agentId, request.getRealEstateCompanyId());
            }
        }

        if (agentId == null) requireOwnCompany(property, "update");

        String identityBefore = identityOf(property);
        propertyMapper.updateEntity(property, request);
        applyListingRules(property);
        Property updated = propertyRepository.save(property);
        // What a verification rests on (where it is, which unit, who sells it) was changed: a
        // verified listing is reviewed again.
        if (!identityBefore.equals(identityOf(updated))) {
            eventPublisher.publishEvent(
                    new com.housingplatform.property.dto.PropertyIdentityChanged(
                            updated.getId(), "address, unit, building or seller"));
        }
        PropertyResponse response = propertyMapper.toResponseWithImages(updated);
        enrichSingleResponse(response, updated);
        eventPublisher.publishEvent(
                new SupportRagIndexEvents.RagIndexPropertyEvent(updated.getId()));
        return response;
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#id"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public void deleteProperty(UUID id, UUID agentId) {
        Property property =
                propertyRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Property", id));

        // Validate agent can manage this property (skip if admin)
        if (agentId != null && !UserContext.isAdmin()) {
            AgentResponse agent = agentService.getAgentById(agentId);

            // Check if agent is super agent of the organization that owns the property
            boolean isSuperAgent =
                    Boolean.TRUE.equals(agent.getIsSuperAgent())
                            && sameCompany(
                                    agent.getOrganizationId(), property.getRealEstateCompanyId());

            // Allow if: agent owns the property OR agent is super agent of the organization
            if (!managesProperty(property, agentId, agent.getOrganizationId()) && !isSuperAgent) {
                throw new BusinessException(
                        "Agent can only delete properties they manage or if they are super agent of the organization");
            }

            // Validate the property belongs to the agent's organization
            if (!sameCompany(agent.getOrganizationId(), property.getRealEstateCompanyId())) {
                throw new BusinessException("Property does not belong to your organization");
            }
        }

        if (agentId == null) requireOwnCompany(property, "delete");

        if (!purchaseOrderRepository.findByPropertyIdOrderByCreatedAtDesc(id).isEmpty()) {
            // An order is the buyer's record and is kept; so the property it is for stays too.
            throw new BusinessException(
                    "This property has purchase orders, which are kept as the buyers' records, so"
                            + " it cannot be deleted. Set its status to Withdrawn to take it off the"
                            + " market.");
        }

        UUID propertyId = property.getId();
        if (property.getBuilding() != null) property.getBuilding().getUnits().remove(property);
        propertyRepository.delete(property);
        eventPublisher.publishEvent(
                new SupportRagIndexEvents.RagDeleteRagSourceEvent(
                        SupportRagSourceType.PROPERTY, propertyId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PropertyResponse> getPropertiesByCompanyId(UUID companyId) {
        List<Property> properties = propertyRepository.findByRealEstateCompanyId(companyId);
        return toResponseWithImagesAndSponsorship(properties);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PropertyResponse> getMyOrganizationProperties() {
        return getPropertiesByCompanyId(currentAgentOrganizationId());
    }

    @Override
    @Transactional(readOnly = true)
    public void assertCallerBelongsToOrganization(UUID organizationId) {
        if (UserContext.isAdmin()) {
            return;
        }
        if (!currentAgentOrganizationId().equals(organizationId)) {
            throw new BusinessException(
                    "You can only view properties belonging to your own organization");
        }
    }

    /**
     * The organization of the agent making the request.
     *
     * <p>Resolving it here rather than accepting it as a path variable is the point: the caller
     * cannot name someone else's company.
     */
    private UUID currentAgentOrganizationId() {
        AgentResponse agent = agentService.getAgentByUserId(UserContext.getCurrentUserId());
        UUID organizationId = agent.getOrganizationId();
        if (organizationId == null) {
            throw new BusinessException("This agent is not linked to an organization");
        }
        return organizationId;
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "availablePropertiesByOrg")
    public List<PropertyResponse> getAvailablePropertiesByCompanyIdForMarketplace(UUID companyId) {
        Organization companyOrg = organizationRepository.findById(companyId).orElse(null);
        if (companyOrg == null || !OrganizationPublicVisibility.isPubliclyListed(companyOrg)) {
            return List.of();
        }
        List<Property> properties =
                propertyRepository.findByRealEstateCompanyId(companyId).stream()
                        .filter(p -> p.getStatus() == Property.PropertyStatus.AVAILABLE)
                        .collect(Collectors.toList());
        if (properties.isEmpty()) {
            return List.of();
        }
        Set<UUID> organizationIds =
                properties.stream()
                        .map(Property::getRealEstateCompanyId)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<UUID, Organization> organizationsMap =
                organizationIds.isEmpty()
                        ? java.util.Collections.emptyMap()
                        : organizationRepository.findAllById(organizationIds).stream()
                                .collect(
                                        Collectors.toMap(Organization::getId, Function.identity()));
        List<SponsorshipApplication> activeApplications =
                sponsorshipApplicationRepository.findAllActiveApplications(
                        java.time.LocalDateTime.now());
        Map<UUID, SponsorshipApplication> applicationMap =
                activeApplications.stream()
                        .collect(
                                Collectors.toMap(
                                        app -> app.getOrganization().getId(),
                                        Function.identity(),
                                        PropertyServiceImpl::pickHigherSponsorshipTier));
        return withSponsorship(properties, organizationsMap, applicationMap);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PropertyResponse> getPropertiesByAgentId(UUID agentId) {
        List<Property> properties = propertyRepository.findByAgentId(agentId);
        return toResponseWithImagesAndSponsorship(properties);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PropertyResponse> toResponseWithImagesAndSponsorship(List<Property> properties) {
        if (properties == null || properties.isEmpty()) {
            return List.of();
        }
        Set<UUID> organizationIds =
                properties.stream()
                        .map(Property::getRealEstateCompanyId)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<UUID, Organization> organizationsMap =
                organizationIds.isEmpty()
                        ? java.util.Collections.emptyMap()
                        : organizationRepository.findAllById(organizationIds).stream()
                                .collect(
                                        Collectors.toMap(Organization::getId, Function.identity()));
        List<SponsorshipApplication> activeApplications =
                sponsorshipApplicationRepository.findAllActiveApplications(
                        java.time.LocalDateTime.now());
        Map<UUID, SponsorshipApplication> applicationMap =
                activeApplications.stream()
                        .collect(
                                Collectors.toMap(
                                        app -> app.getOrganization().getId(),
                                        Function.identity(),
                                        PropertyServiceImpl::pickHigherSponsorshipTier));
        return withSponsorship(properties, organizationsMap, applicationMap);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "propertiesSearch")
    public List<PropertyResponse> searchProperties(
            String companyName,
            String city,
            String state,
            String country,
            String title,
            Integer limit) {
        Specification<Property> spec = Specification.where(null);

        // Only return AVAILABLE properties for public search
        spec =
                spec.and(
                        (root, query, cb) ->
                                cb.equal(root.get("status"), Property.PropertyStatus.AVAILABLE));

        // Search by title (partial match)
        if (title != null && !title.trim().isEmpty()) {
            String titleLower = title.toLowerCase();
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.like(cb.lower(root.get("title")), "%" + titleLower + "%"));
        }

        // Search by city
        if (city != null && !city.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.like(
                                            cb.lower(root.get("city")),
                                            "%" + city.toLowerCase() + "%"));
        }

        // Search by state
        if (state != null && !state.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.like(
                                            cb.lower(root.get("state")),
                                            "%" + state.toLowerCase() + "%"));
        }

        // Search by country
        if (country != null && !country.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.like(
                                            cb.lower(root.get("country")),
                                            "%" + country.toLowerCase() + "%"));
        }

        // Get all matching properties
        List<Property> properties = propertyRepository.findAll(spec);

        // Filter by company name if provided
        if (companyName != null && !companyName.trim().isEmpty()) {
            String companyNameLower = companyName.toLowerCase();
            List<UUID> matchingCompanyIds =
                    organizationRepository.findAll().stream()
                            .filter(org -> org.getName().toLowerCase().contains(companyNameLower))
                            .map(Organization::getId)
                            .collect(Collectors.toList());

            properties =
                    properties.stream()
                            .filter(
                                    p ->
                                            p.getRealEstateCompanyId() != null
                                                    && matchingCompanyIds.contains(
                                                            p.getRealEstateCompanyId()))
                            .collect(Collectors.toList());
        }

        // Limit results
        if (limit != null && limit > 0) {
            properties = properties.stream().limit(limit).collect(Collectors.toList());
        }

        // Fetch organizations for company names (optimized: single query instead of
        // N+1)
        Set<UUID> organizationIds =
                properties.stream()
                        .map(Property::getRealEstateCompanyId)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet());

        Map<UUID, Organization> organizationsMap =
                organizationIds.isEmpty()
                        ? java.util.Collections.emptyMap()
                        : organizationRepository.findAllById(organizationIds).stream()
                                .collect(
                                        Collectors.toMap(Organization::getId, Function.identity()));

        // Fetch all active sponsorship applications
        List<SponsorshipApplication> activeApplications =
                sponsorshipApplicationRepository.findAllActiveApplications(
                        java.time.LocalDateTime.now());
        Map<UUID, SponsorshipApplication> applicationMap =
                activeApplications.stream()
                        .collect(
                                Collectors.toMap(
                                        app -> app.getOrganization().getId(),
                                        Function.identity(),
                                        PropertyServiceImpl::pickHigherSponsorshipTier));

        List<Property> sortedProperties =
                properties.stream()
                        .sorted(
                                Comparator.comparing(
                                                (Property p) -> {
                                                    SponsorshipApplication application =
                                                            applicationMap.get(
                                                                    p.getRealEstateCompanyId());
                                                    if (application != null
                                                            && application.isActive()) {
                                                        return application
                                                                .getSponsorship()
                                                                .getType()
                                                                .tierRank();
                                                    }
                                                    return 100;
                                                })
                                        .thenComparing(
                                                Property::getCreatedAt, Comparator.reverseOrder()))
                        .collect(Collectors.toList());

        // Exclude properties from organizations not publicly listed (public search)
        List<Property> visibleProperties =
                sortedProperties.stream()
                        .filter(
                                p -> {
                                    Organization org =
                                            organizationsMap.get(p.getRealEstateCompanyId());
                                    return org == null
                                            || OrganizationPublicVisibility.isPubliclyListed(org);
                                })
                        .collect(Collectors.toList());

        // Map to response and enrich with company names and sponsorship info
        return withSponsorship(visibleProperties, organizationsMap, applicationMap);
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#id"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyResponse uploadPropertyMedia(
            UUID id, List<MultipartFile> files, List<String> captions, UUID agentId) {
        Property property =
                propertyRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Property", id));

        // Validate agent can manage this property (skip if admin)
        if (agentId != null && !UserContext.isAdmin()) {
            AgentResponse agent = agentService.getAgentById(agentId);
            boolean isSuperAgent =
                    Boolean.TRUE.equals(agent.getIsSuperAgent())
                            && sameCompany(
                                    agent.getOrganizationId(), property.getRealEstateCompanyId());

            if (!managesProperty(property, agentId, agent.getOrganizationId()) && !isSuperAgent) {
                throw new BusinessException(
                        "Agent can only update properties they manage or if they are super agent of the organization");
            }
        }

        if (agentId == null) requireOwnCompany(property, "update");

        if (files == null || files.isEmpty()) {
            throw new BusinessException("At least one file must be provided");
        }

        // Get current max display order
        List<MediaAttachment> existingImages =
                mediaAttachmentRepository.findByPropertyIdOrderByDisplayOrderAsc(id);
        int nextDisplayOrder =
                existingImages.isEmpty()
                        ? 0
                        : existingImages.stream()
                                        .mapToInt(MediaAttachment::getDisplayOrder)
                                        .max()
                                        .orElse(0)
                                + 1;

        List<MediaAttachment> newImages = new ArrayList<>();

        for (int i = 0; i < files.size(); i++) {
            MultipartFile file = files.get(i);

            if (file.isEmpty()) {
                continue;
            }

            // Validate file size
            if (file.getSize() > MAX_FILE_SIZE) {
                throw new BusinessException(
                        "File " + file.getOriginalFilename() + " exceeds maximum size of 100MB");
            }

            // Validate file type (images and videos)
            String contentType = file.getContentType();
            if (contentType == null
                    || (!contentType.startsWith("image/") && !contentType.startsWith("video/"))) {
                throw new BusinessException(
                        "File " + file.getOriginalFilename() + " must be an image or video");
            }

            String caption = (captions != null && i < captions.size()) ? captions.get(i) : null;
            boolean isVideo = contentType != null && contentType.startsWith("video/");

            // Save file on server and store only the URL in DB
            String imageUrl = mediaStorageService.save(file, "properties/" + id);

            MediaAttachment attachment =
                    MediaAttachment.builder()
                            .property(property)
                            .imageUrl(imageUrl)
                            .contentType(contentType)
                            .fileName(file.getOriginalFilename())
                            .caption(caption)
                            .displayOrder(nextDisplayOrder + i)
                            .isPrimary(
                                    existingImages.isEmpty()
                                            && i == 0) // First image is primary if no existing
                            // images
                            .mediaKind(
                                    isVideo
                                            ? MediaAttachment.MediaKind.VIDEO
                                            : MediaAttachment.MediaKind.IMAGE)
                            .build();

            newImages.add(attachment);
        }

        // Save all new attachments
        if (!newImages.isEmpty()) {
            mediaAttachmentRepository.saveAll(newImages);
        }

        Property updated = propertyRepository.findById(id).orElse(property);
        PropertyResponse response = propertyMapper.toResponseWithImages(updated);
        enrichSingleResponse(response, updated);
        return response;
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#id"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyResponse deletePropertyImage(UUID id, UUID imageId, UUID agentId) {
        Property property =
                propertyRepository
                        .findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Property", id));

        MediaAttachment image =
                mediaAttachmentRepository
                        .findByIdAndPropertyId(imageId, id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("MediaAttachment", imageId));

        // Validate agent can manage this property (skip if admin)
        if (agentId != null && !UserContext.isAdmin()) {
            AgentResponse agent = agentService.getAgentById(agentId);
            boolean isSuperAgent =
                    Boolean.TRUE.equals(agent.getIsSuperAgent())
                            && sameCompany(
                                    agent.getOrganizationId(), property.getRealEstateCompanyId());

            if (!managesProperty(property, agentId, agent.getOrganizationId()) && !isSuperAgent) {
                throw new BusinessException(
                        "Agent can only update properties they manage or if they are super agent of the organization");
            }
        }

        if (agentId == null) requireOwnCompany(property, "update");

        boolean wasPrimary = image.getIsPrimary();
        mediaStorageService.deleteByUrl(image.getImageUrl());
        mediaAttachmentRepository.delete(image);

        // If this was the primary image, set the first remaining image as primary
        if (wasPrimary) {
            List<MediaAttachment> remainingImages =
                    mediaAttachmentRepository.findByPropertyIdOrderByDisplayOrderAsc(id);
            if (!remainingImages.isEmpty()) {
                MediaAttachment newPrimary = remainingImages.get(0);
                newPrimary.setIsPrimary(true);
                mediaAttachmentRepository.save(newPrimary);
            }
        }

        Property updated = propertyRepository.findById(id).orElse(property);
        PropertyResponse response = propertyMapper.toResponseWithImages(updated);
        enrichSingleResponse(response, updated);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public org.springframework.http.ResponseEntity<byte[]> getPropertyImageFile(
            UUID id, UUID imageId) {
        MediaAttachment image =
                mediaAttachmentRepository
                        .findByIdAndPropertyId(imageId, id)
                        .orElseThrow(
                                () -> new ResourceNotFoundException("MediaAttachment", imageId));

        String imageUrl = image.getImageUrl();
        if (mediaStorageService.isUploadsUrl(imageUrl)) {
            try (var in = mediaStorageService.getInputStream(imageUrl)) {
                byte[] body = in.readAllBytes();
                String contentType = image.getContentType();
                if (contentType == null || contentType.isEmpty()) {
                    contentType = "application/octet-stream";
                }
                org.springframework.http.HttpHeaders headers =
                        new org.springframework.http.HttpHeaders();
                headers.setContentType(
                        org.springframework.http.MediaType.parseMediaType(contentType));
                headers.setContentLength(body.length);
                if (image.getFileName() != null) {
                    headers.setContentDispositionFormData("inline", image.getFileName());
                }
                return org.springframework.http.ResponseEntity.ok().headers(headers).body(body);
            } catch (IOException e) {
                throw new ResourceNotFoundException("Image file not found on disk");
            }
        }

        if (!image.hasFileData()) {
            throw new ResourceNotFoundException("Image file data not found");
        }

        String contentType = image.getContentType();
        if (contentType == null || contentType.isEmpty()) {
            contentType = "application/octet-stream";
        }

        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.parseMediaType(contentType));
        headers.setContentLength(image.getFileData().length);
        if (image.getFileName() != null) {
            headers.setContentDispositionFormData("inline", image.getFileName());
        }

        return org.springframework.http.ResponseEntity.ok()
                .headers(headers)
                .body(image.getFileData());
    }

    @Override
    @Transactional(readOnly = true)
    public FirstPropertyMediaResponse getFirstPropertyMediaForOrganization(UUID organizationId) {
        String imageUrl = null;
        String videoUrl = null;
        List<Property> properties = propertyRepository.findByRealEstateCompanyId(organizationId);
        for (Property property : properties) {
            if (imageUrl != null && videoUrl != null) {
                break;
            }
            List<MediaAttachment> attachments =
                    mediaAttachmentRepository.findByPropertyIdOrderByDisplayOrderAsc(
                            property.getId());
            for (MediaAttachment att : attachments) {
                String url =
                        att.getImageUrl() != null && !att.getImageUrl().isBlank()
                                ? att.getImageUrl()
                                : att.hasFileData()
                                        ? "/api/v1/properties/"
                                                + property.getId()
                                                + "/images/"
                                                + att.getId()
                                                + "/file"
                                        : null;
                if (url == null || url.isBlank()) {
                    continue;
                }
                if (imageUrl == null && att.getMediaKind() == MediaAttachment.MediaKind.IMAGE) {
                    imageUrl = url;
                }
                if (videoUrl == null && att.getMediaKind() == MediaAttachment.MediaKind.VIDEO) {
                    videoUrl = url;
                }
                if (imageUrl != null && videoUrl != null) {
                    break;
                }
            }
        }
        return FirstPropertyMediaResponse.builder().imageUrl(imageUrl).videoUrl(videoUrl).build();
    }

    private static SponsorshipApplication pickHigherSponsorshipTier(
            SponsorshipApplication existing, SponsorshipApplication replacement) {
        int r = replacement.getSponsorship().getType().tierRank();
        int e = existing.getSponsorship().getType().tierRank();
        return r < e ? replacement : existing;
    }

    /**
     * A signed-in user who is not an agent (a company's own account) may change only the properties
     * of the company they sign in for; an admin may change any. Without this a realtor account with
     * no agent record skipped every check.
     */
    private static void requireOwnCompany(Property property, String action) {
        if (UserContext.isAdmin()) return;
        UUID company = UserContext.getCurrentUserOrganizationId().orElse(null);
        if (!sameCompany(company, property.getRealEstateCompanyId())) {
            throw new BusinessException(
                    "You can only " + action + " properties of your own company");
        }
    }

    /**
     * Null-safe: an agent with no company, or a property with no company, is never "the same
     * company".
     */
    private static boolean sameCompany(UUID agentCompanyId, UUID propertyCompanyId) {
        return agentCompanyId != null && agentCompanyId.equals(propertyCompanyId);
    }

    /**
     * The agent manages the property: it is theirs, or it has no managing agent (seeded and
     * imported properties) and belongs to the agent's company. A property with no agent used to
     * throw a NullPointerException here and fail every edit with a server error.
     */
    static boolean managesProperty(Property property, UUID agentId, UUID agentCompanyId) {
        if (property.getAgentId() == null) {
            return sameCompany(agentCompanyId, property.getRealEstateCompanyId());
        }
        return property.getAgentId().equals(agentId);
    }

    /**
     * Rules every saved property follows.
     *
     * <ul>
     *   <li>No price in either currency means "Price on request", stored as ETB 1, the smallest
     *       price the database check allows and what the site shows as "Price on request" (the form
     *       calls the price optional; without this the insert failed with a server error).
     *   <li>A shop has no bedrooms or bathrooms and is not "furnished".
     * </ul>
     */
    static void applyListingRules(Property property) {
        boolean hasEtb = property.getPriceETB() != null && property.getPriceETB().signum() > 0;
        boolean hasUsd = property.getPriceUSD() != null && property.getPriceUSD().signum() > 0;
        if (!hasEtb && !hasUsd) {
            property.setPriceETB(java.math.BigDecimal.ONE);
        }
        if (property.getType() == Property.PropertyType.SHOP) {
            property.setBedrooms(null);
            property.setBathrooms(null);
            property.setIsFullyFurnished(false);
        }
    }
}
