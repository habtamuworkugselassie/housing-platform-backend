package com.housingplatform.market.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.dto.MarketDtos.AttributeDef;
import com.housingplatform.market.dto.MarketDtos.CategoryRequest;
import com.housingplatform.market.dto.MarketDtos.CategoryResponse;
import com.housingplatform.market.dto.SeedCategory;
import com.housingplatform.market.dto.SeedGroup;
import com.housingplatform.market.repository.MarketCategoryRepository;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.market.service.MarketCategoryService;
import com.housingplatform.market.service.MarketSeedData;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link MarketCategoryService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class MarketCategoryServiceImpl implements MarketCategoryService {

    private static final TypeReference<List<AttributeDef>> ATTRS = new TypeReference<>() {};

    private final MarketCategoryRepository categories;
    private final MarketListingRepository listings;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------------------ seed

    /** Creates missing groups and categories and fills schemas on migrated rows that have none. */
    @Override
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedIfMissing() {
        for (SeedGroup g : MarketSeedData.GROUPS) {
            MarketCategory group =
                    categories
                            .findBySlug(g.slug())
                            .orElseGet(
                                    () ->
                                            categories.save(
                                                    MarketCategory.builder()
                                                            .slug(g.slug())
                                                            .nameEn(g.nameEn())
                                                            .nameAm(g.nameAm())
                                                            .kind(
                                                                    MarketCategory.Kind.valueOf(
                                                                            g.kind()))
                                                            .allowedOrgTypes(g.orgTypes())
                                                            .sortOrder(
                                                                    10
                                                                            * (MarketSeedData.GROUPS
                                                                                            .indexOf(
                                                                                                    g)
                                                                                    + 1))
                                                            .build()));
            if (group.getNameAm() == null) group.setNameAm(g.nameAm());
            int i = 0;
            for (SeedCategory c : g.cats()) {
                i += 10;
                Optional<MarketCategory> existing = categories.findBySlug(c.slug());
                if (existing.isEmpty()) {
                    categories.save(
                            MarketCategory.builder()
                                    .parent(group)
                                    .slug(c.slug())
                                    .nameEn(c.nameEn())
                                    .nameAm(c.nameAm())
                                    .kind(MarketCategory.Kind.valueOf(c.kind()))
                                    .allowedOrgTypes(c.orgTypes())
                                    .baseUnit(c.baseUnit())
                                    .tenderable(c.tenderable())
                                    .attributeSchema(write(c.attrs()))
                                    .sortOrder(group.getSortOrder() * 10 + i)
                                    .build());
                } else {
                    MarketCategory m = existing.get();
                    boolean changed = false;
                    if (m.getParent() == null && !m.getSlug().equals(group.getSlug())) {
                        m.setParent(group);
                        changed = true;
                    }
                    if (m.getNameAm() == null || m.getNameAm().isBlank()) {
                        m.setNameAm(c.nameAm());
                        changed = true;
                    }
                    if (m.getAttributeSchema() == null || m.getAttributeSchema().isBlank()) {
                        m.setAttributeSchema(write(c.attrs()));
                        changed = true;
                    }
                    if (m.getBaseUnit() == null) {
                        m.setBaseUnit(c.baseUnit());
                        changed = true;
                    }
                    if (changed) categories.save(m);
                }
            }
        }
    }

    // ------------------------------------------------------------------ reads

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> tree(boolean includeInactive) {
        List<MarketCategory> all =
                includeInactive
                        ? categories.findAllByOrderBySortOrderAscNameEnAsc()
                        : categories.findByActiveTrueOrderBySortOrderAscNameEnAsc();
        Map<UUID, List<MarketCategory>> byParent = new LinkedHashMap<>();
        List<MarketCategory> roots = new ArrayList<>();
        for (MarketCategory c : all) {
            if (c.getParent() == null) roots.add(c);
            else byParent.computeIfAbsent(c.getParent().getId(), k -> new ArrayList<>()).add(c);
        }
        return roots.stream()
                .map(
                        r -> {
                            CategoryResponse res = toResponse(r, true);
                            res.setChildren(
                                    byParent.getOrDefault(r.getId(), List.of()).stream()
                                            .map(c -> toResponse(c, true))
                                            .toList());
                            res.setPublishedCount(
                                    res.getChildren().stream()
                                            .mapToLong(CategoryResponse::getPublishedCount)
                                            .sum());
                            return res;
                        })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public MarketCategory load(UUID id) {
        return categories
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }

    @Override
    @Transactional(readOnly = true)
    public MarketCategory loadBySlug(String slug) {
        return categories
                .findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Category " + slug));
    }

    @Override
    public List<AttributeDef> schemaOf(MarketCategory c) {
        if (c.getAttributeSchema() == null || c.getAttributeSchema().isBlank()) return List.of();
        try {
            return objectMapper.readValue(c.getAttributeSchema(), ATTRS);
        } catch (Exception e) {
            log.warn("Bad attribute schema on category {}: {}", c.getSlug(), e.getMessage());
            return List.of();
        }
    }

    // ------------------------------------------------------------------ admin

    @Override
    @Transactional
    public CategoryResponse create(CategoryRequest r) {
        String slug =
                MarketCategoryService.slugOf(r.getSlug() != null ? r.getSlug() : r.getNameEn());
        if (categories.existsBySlugIgnoreCase(slug))
            throw new BusinessException("Slug already used: " + slug);
        MarketCategory c = MarketCategory.builder().slug(slug).nameEn(r.getNameEn().trim()).build();
        apply(c, r);
        return toResponse(categories.save(c), true);
    }

    @Override
    @Transactional
    public CategoryResponse update(UUID id, CategoryRequest r) {
        MarketCategory c = load(id);
        if (r.getSlug() != null && !r.getSlug().isBlank()) {
            String slug = MarketCategoryService.slugOf(r.getSlug());
            if (!slug.equalsIgnoreCase(c.getSlug()) && categories.existsBySlugIgnoreCase(slug)) {
                throw new BusinessException("Slug already used: " + slug);
            }
            c.setSlug(slug);
        }
        if (r.getNameEn() != null && !r.getNameEn().isBlank()) c.setNameEn(r.getNameEn().trim());
        apply(c, r);
        return toResponse(categories.save(c), true);
    }

    @Override
    @Transactional
    public void delete(UUID id) {
        MarketCategory c = load(id);
        if (listings.countByCategoryId(id) > 0) {
            throw new BusinessException("Category still has listings; deactivate it instead");
        }
        if (!categories.findByParentIdOrderBySortOrderAsc(id).isEmpty()) {
            throw new BusinessException("Category still has sub-categories");
        }
        categories.delete(c);
    }

    private void apply(MarketCategory c, CategoryRequest r) {
        if (r.getParentId() != null) {
            MarketCategory parent = load(r.getParentId());
            if (parent.getParent() != null)
                throw new BusinessException("Only two levels are supported");
            c.setParent(parent);
        }
        if (r.getNameAm() != null) c.setNameAm(r.getNameAm().trim());
        if (r.getKind() != null) c.setKind(r.getKind());
        if (r.getAllowedOrgTypes() != null) {
            c.setAllowedOrgTypes(
                    r.getAllowedOrgTypes().stream()
                            .map(Enum::name)
                            .collect(Collectors.joining(",")));
        }
        if (r.getBaseUnit() != null) c.setBaseUnit(r.getBaseUnit().trim());
        if (r.getAttributes() != null) {
            for (AttributeDef a : r.getAttributes()) {
                if (a.getKey() == null || !a.getKey().matches("[a-zA-Z][a-zA-Z0-9_]{0,79}")) {
                    throw new BusinessException(
                            "Attribute keys must be alphanumeric: " + a.getKey());
                }
                if (a.getType() == null)
                    throw new BusinessException("Attribute type is required: " + a.getKey());
            }
            c.setAttributeSchema(write(r.getAttributes()));
        }
        if (r.getTenderable() != null) c.setTenderable(r.getTenderable());
        if (r.getSortOrder() != null) c.setSortOrder(r.getSortOrder());
        if (r.getActive() != null) c.setActive(r.getActive());
    }

    // ------------------------------------------------------------------ mapping

    @Override
    public CategoryResponse toResponse(MarketCategory c, boolean withCounts) {
        return CategoryResponse.builder()
                .id(c.getId())
                .parentId(c.getParent() != null ? c.getParent().getId() : null)
                .slug(c.getSlug())
                .nameEn(c.getNameEn())
                .nameAm(c.getNameAm())
                .kind(c.getKind())
                .allowedOrgTypes(new ArrayList<>(c.allowedTypes()))
                .baseUnit(c.getBaseUnit())
                .attributes(schemaOf(c))
                .tenderable(c.isTenderable())
                .sortOrder(c.getSortOrder())
                .active(c.isActive())
                .publishedCount(
                        withCounts && c.getParent() != null
                                ? listings.countByCategoryIdAndStatus(
                                        c.getId(), MarketListing.Status.PUBLISHED)
                                : 0)
                .children(List.of())
                .build();
    }

    private String write(List<AttributeDef> attrs) {
        try {
            return objectMapper.writeValueAsString(attrs == null ? List.of() : attrs);
        } catch (Exception e) {
            throw new BusinessException("Cannot store attribute schema");
        }
    }

    /** Public JSON for the schema editor and the seller form. */
    public static boolean allowsType(MarketCategory c, Organization.OrganizationType t) {
        return c.allows(t);
    }
}
