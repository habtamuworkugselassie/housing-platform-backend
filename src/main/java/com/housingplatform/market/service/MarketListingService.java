package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.SponsorshipApplicationRepository;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.market.domain.MarketListing;
import com.housingplatform.market.domain.MarketListingAttribute;
import com.housingplatform.market.domain.MarketListingPriceHistory;
import com.housingplatform.market.dto.MarketDtos.*;
import com.housingplatform.market.repository.MarketCategoryRepository;
import com.housingplatform.market.repository.MarketListingPriceHistoryRepository;
import com.housingplatform.market.repository.MarketListingRepository;
import com.housingplatform.media.domain.MediaAttachment;
import com.housingplatform.media.repository.MediaAttachmentRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.repository.ReviewRepository;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Products & services listings: public search and detail, seller self-service, admin moderation.
 * Sellers are members of an organization whose type the category allows; verified organizations
 * publish directly, others go through review.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MarketListingService {

    /** Types that may list anything at all. Banks keep their credit products elsewhere. */
    public static final Set<Organization.OrganizationType> SELLER_TYPES =
            EnumSet.of(
                    Organization.OrganizationType.SUPPLIER,
                    Organization.OrganizationType.CONTRACTOR,
                    Organization.OrganizationType.FINISHING_CONTRACTOR,
                    Organization.OrganizationType.CONSULTANT_ARCHITECT,
                    Organization.OrganizationType.INSURANCE,
                    Organization.OrganizationType.MEDIA_COMPANY,
                    Organization.OrganizationType.REAL_ESTATE_COMPANY,
                    Organization.OrganizationType.DEVELOPER);

    private static final long MAX_FILE_SIZE = 25L * 1024 * 1024;
    private static final int MAX_IMAGES = 12;
    private static final int MAX_DOCUMENTS = 10;

    /** Drawings and designs: PDF, CAD exchange formats, BIM and sketch files, plus images. */
    private static final Set<String> DOCUMENT_EXTENSIONS =
            Set.of(
                    "pdf", "dwg", "dxf", "dwf", "ifc", "rvt", "skp", "pln", "png", "jpg", "jpeg",
                    "webp", "svg", "zip");

    private static final BigDecimal VAT = new BigDecimal("0.15");

    private final MarketListingRepository listings;
    private final MarketCategoryRepository categories;
    private final MarketCategoryService categoryService;
    private final MarketListingPriceHistoryRepository priceHistory;
    private final OrganizationRepository organizations;
    private final SponsorshipApplicationRepository sponsorshipApplications;
    private final MediaAttachmentRepository media;
    private final MediaStorageService storage;
    private final ReviewRepository reviews;

    // ------------------------------------------------------------------ public

    public record SearchFilters(
            MarketCategory.Kind kind,
            String category,
            String q,
            BigDecimal priceMin,
            BigDecimal priceMax,
            Boolean verifiedOnly,
            Boolean inStock,
            String region,
            UUID organizationId,
            Map<String, String> attributes,
            String sort) {}

    @Transactional(readOnly = true)
    public Page<ListingResponse> search(SearchFilters f, int page, int size) {
        Specification<MarketListing> spec = MarketListingSpecs.published();
        if (f.kind() != null) spec = spec.and(MarketListingSpecs.kind(f.kind()));
        if (f.category() != null && !f.category().isBlank()) {
            MarketCategory c = categoryService.loadBySlug(f.category().trim());
            List<UUID> ids = new ArrayList<>();
            ids.add(c.getId());
            if (c.getParent() == null) {
                categories
                        .findByParentIdOrderBySortOrderAsc(c.getId())
                        .forEach(ch -> ids.add(ch.getId()));
            }
            spec = spec.and(MarketListingSpecs.categoryIn(ids));
        }
        if (f.q() != null && !f.q().isBlank())
            spec = spec.and(MarketListingSpecs.text(f.q().trim()));
        if (f.priceMin() != null || f.priceMax() != null) {
            spec = spec.and(MarketListingSpecs.priceBetween(f.priceMin(), f.priceMax()));
        }
        if (Boolean.TRUE.equals(f.verifiedOnly()))
            spec = spec.and(MarketListingSpecs.verifiedSeller());
        if (Boolean.TRUE.equals(f.inStock())) spec = spec.and(MarketListingSpecs.inStock());
        if (f.region() != null && !f.region().isBlank())
            spec = spec.and(MarketListingSpecs.deliversTo(f.region().trim()));
        if (f.organizationId() != null)
            spec = spec.and(MarketListingSpecs.organization(f.organizationId()));
        if (f.attributes() != null) {
            for (Map.Entry<String, String> e : f.attributes().entrySet()) {
                if (e.getValue() == null || e.getValue().isBlank()) continue;
                spec = spec.and(MarketListingSpecs.attribute(e.getKey(), e.getValue()));
            }
        }
        Pageable pageable =
                PageRequest.of(
                        Math.max(0, page), Math.min(Math.max(1, size), 60), sortOf(f.sort()));
        return listings.findAll(spec, pageable).map(l -> toResponse(l, false));
    }

    private static Sort sortOf(String sort) {
        if (sort == null) sort = "relevance";
        return switch (sort) {
            case "priceAsc" -> Sort.by(
                    Sort.Order.asc("unitPrice").nullsLast(),
                    Sort.Order.asc("priceFrom").nullsLast());
            case "priceDesc" -> Sort.by(
                    Sort.Order.desc("unitPrice").nullsLast(),
                    Sort.Order.desc("priceTo").nullsLast());
            case "rating" -> Sort.by(
                    Sort.Order.desc("ratingAvg").nullsLast(), Sort.Order.desc("ratingCount"));
            case "newest" -> Sort.by(Sort.Order.desc("publishedAt").nullsLast());
            default -> Sort.by(
                    Sort.Order.desc("featured"),
                    Sort.Order.desc("viewCount"),
                    Sort.Order.desc("publishedAt").nullsLast());
        };
    }

    @Transactional
    public ListingResponse publicDetail(String slug) {
        MarketListing l =
                listings.findBySlug(slug)
                        .orElseThrow(() -> new ResourceNotFoundException("Listing " + slug));
        if (!l.isPublic()) throw new ResourceNotFoundException("Listing " + slug);
        listings.incrementViews(l.getId());
        return toResponse(l, true);
    }

    /**
     * The public listing for crawlers: same visibility rule as {@link #publicDetail}, but not
     * counted as a view.
     */
    @Transactional(readOnly = true)
    public ListingResponse seoDetail(String slug) {
        MarketListing l =
                listings.findBySlug(slug)
                        .orElseThrow(() -> new ResourceNotFoundException("Listing " + slug));
        if (!l.isPublic()) throw new ResourceNotFoundException("Listing " + slug);
        return toResponse(l, false);
    }

    @Transactional(readOnly = true)
    public boolean existsPublic(String slug) {
        return listings.findBySlug(slug).map(MarketListing::isPublic).orElse(false);
    }

    @Transactional(readOnly = true)
    public List<PricePoint> priceHistory(UUID id) {
        MarketListing l = load(id);
        if (!l.isPublic() && !canManage(l)) throw new ResourceNotFoundException("Listing", id);
        return priceHistory.findTop60ByListingIdOrderByRecordedAtDesc(id).stream()
                .map(
                        h ->
                                PricePoint.builder()
                                        .recordedAt(h.getRecordedAt())
                                        .unitPrice(h.getUnitPrice())
                                        .priceFrom(h.getPriceFrom())
                                        .priceTo(h.getPriceTo())
                                        .currency(h.getCurrency())
                                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public CompareResponse compare(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) throw new BusinessException("Choose listings to compare");
        if (ids.size() > 4) throw new BusinessException("Compare up to four listings");
        List<MarketListing> rows =
                listings.findAllById(ids).stream().filter(MarketListing::isPublic).toList();
        if (rows.isEmpty()) throw new ResourceNotFoundException("Listings not found");
        MarketCategory cat = rows.get(0).getCategory();
        if (rows.stream().anyMatch(r -> !r.getCategory().getId().equals(cat.getId()))) {
            throw new BusinessException("Listings must be in the same category to compare");
        }
        Map<UUID, BigDecimal> norm = new LinkedHashMap<>();
        for (MarketListing r : rows) norm.put(r.getId(), normalisedPrice(r));
        Map<String, UUID> best = new LinkedHashMap<>();
        norm.entrySet().stream()
                .filter(e -> e.getValue() != null)
                .min(Map.Entry.comparingByValue())
                .ifPresent(e -> best.put("price", e.getKey()));
        rows.stream()
                .filter(r -> r.getLeadTimeDays() != null)
                .min(Comparator.comparing(MarketListing::getLeadTimeDays))
                .ifPresent(r -> best.put("leadTime", r.getId()));
        rows.stream()
                .filter(r -> r.getRatingAvg() != null)
                .max(Comparator.comparing(MarketListing::getRatingAvg))
                .ifPresent(r -> best.put("rating", r.getId()));
        for (AttributeDef def : categoryService.schemaOf(cat)) {
            if (def.getType() != AttributeDef.Type.NUMBER) continue;
            rows.stream()
                    .flatMap(
                            r ->
                                    r.getAttributes().stream()
                                            .filter(
                                                    a ->
                                                            a.getAttrKey().equals(def.getKey())
                                                                    && a.getValueNumber() != null)
                                            .map(a -> Map.entry(r.getId(), a.getValueNumber())))
                    .max(Map.Entry.comparingByValue())
                    .ifPresent(e -> best.put(def.getKey(), e.getKey()));
        }
        return CompareResponse.builder()
                .category(categoryService.toResponse(cat, false))
                .listings(rows.stream().map(r -> toResponse(r, true)).toList())
                .normalisedPrice(norm)
                .best(best)
                .build();
    }

    /**
     * Unit price, VAT inclusive, per the listing's unit (base-unit conversion is a Phase 2 item).
     */
    public static BigDecimal normalisedPrice(MarketListing l) {
        BigDecimal p =
                switch (l.getPriceModel()) {
                    case FIXED, PER_UNIT -> l.getUnitPrice();
                    case RANGE -> l.getPriceFrom();
                    case ON_REQUEST -> null;
                };
        if (p == null) return null;
        if (!l.isVatInclusive()) p = p.multiply(BigDecimal.ONE.add(VAT));
        return p.setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public MarketSummary summary() {
        long sellers =
                listings.findAll(MarketListingSpecs.published()).stream()
                        .map(l -> l.getOrganization().getId())
                        .distinct()
                        .count();
        return MarketSummary.builder()
                .products(
                        listings.countByKindAndStatus(
                                MarketCategory.Kind.PRODUCT, MarketListing.Status.PUBLISHED))
                .services(
                        listings.countByKindAndStatus(
                                MarketCategory.Kind.SERVICE, MarketListing.Status.PUBLISHED))
                .sellers(sellers)
                .categories(
                        categories.findByActiveTrueOrderBySortOrderAscNameEnAsc().stream()
                                .filter(c -> c.getParent() != null)
                                .count())
                .build();
    }

    @Transactional(readOnly = true)
    public List<ListingResponse> publicByOrganization(UUID organizationId) {
        return listings
                .findByOrganizationIdAndStatusOrderByPublishedAtDesc(
                        organizationId, MarketListing.Status.PUBLISHED)
                .stream()
                .map(l -> toResponse(l, false))
                .toList();
    }

    // ------------------------------------------------------------------ seller

    /** The caller's organization, which must be of a selling type and not rejected. */
    @Transactional(readOnly = true)
    public Organization sellerOrganization() {
        UUID orgId =
                UserContext.getCurrentUserOrganizationId()
                        .orElseThrow(
                                () ->
                                        new ForbiddenOperationException(
                                                "Your account is not linked to an organization"));
        Organization org =
                organizations
                        .findById(orgId)
                        .orElseThrow(() -> new ResourceNotFoundException("Organization", orgId));
        if (!SELLER_TYPES.contains(org.getType())) {
            throw new ForbiddenOperationException(
                    "This organization type cannot list products or services");
        }
        if (org.getStatus() == Organization.OrganizationStatus.REJECTED
                || org.getStatus() == Organization.OrganizationStatus.SUSPENDED) {
            throw new ForbiddenOperationException("The organization is not active");
        }
        return org;
    }

    @Transactional(readOnly = true)
    public ReturnPolicyDto returnPolicy() {
        return returnPolicyOf(sellerOrganization());
    }

    /** The seller's return policy; "no returns" until they choose otherwise. */
    @Transactional
    public ReturnPolicyDto updateReturnPolicy(ReturnPolicyDto r) {
        Organization org = sellerOrganization();
        if (r.getType() == Organization.ReturnPolicy.FINITE_WINDOW) {
            if (r.getWindowDays() == null || r.getWindowDays() < 1)
                throw new BusinessException("Say how many days a buyer has to return goods");
            org.setReturnPolicy(Organization.ReturnPolicy.FINITE_WINDOW);
            org.setReturnWindowDays(r.getWindowDays());
            org.setReturnFees(
                    r.getFees() != null ? r.getFees() : Organization.ReturnFees.CUSTOMER_PAYS);
        } else {
            org.setReturnPolicy(Organization.ReturnPolicy.NOT_PERMITTED);
            org.setReturnWindowDays(null);
            org.setReturnFees(null);
        }
        org.setReturnNotes(
                r.getNotes() == null || r.getNotes().isBlank() ? null : r.getNotes().trim());
        organizations.save(org);
        return returnPolicyOf(org);
    }

    static ReturnPolicyDto returnPolicyOf(Organization o) {
        Organization.ReturnPolicy type =
                o.getReturnPolicy() == null
                        ? Organization.ReturnPolicy.NOT_PERMITTED
                        : o.getReturnPolicy();
        return ReturnPolicyDto.builder()
                .type(type)
                .windowDays(
                        type == Organization.ReturnPolicy.FINITE_WINDOW
                                ? o.getReturnWindowDays()
                                : null)
                .fees(type == Organization.ReturnPolicy.FINITE_WINDOW ? o.getReturnFees() : null)
                .notes(o.getReturnNotes())
                .build();
    }

    @Transactional(readOnly = true)
    public List<ListingResponse> mine() {
        Organization org = sellerOrganization();
        return listings.findByOrganizationIdOrderByUpdatedAtDesc(org.getId()).stream()
                .map(l -> toResponse(l, true))
                .toList();
    }

    @Transactional(readOnly = true)
    public ListingResponse mineOne(UUID id) {
        MarketListing l = load(id);
        requireManage(l);
        return toResponse(l, true);
    }

    @Transactional
    public ListingResponse create(ListingRequest r) {
        return create(sellerOrganization(), r);
    }

    /** Admin: create a listing on behalf of an organization. Published straight away when asked. */
    @Transactional
    public ListingResponse createForOrganization(ListingRequest r) {
        if (!UserContext.isAdmin()) throw new ForbiddenOperationException("Admins only");
        if (r.getOrganizationId() == null)
            throw new BusinessException("Choose the organization the listing belongs to");
        Organization org =
                organizations
                        .findById(r.getOrganizationId())
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "Organization", r.getOrganizationId()));
        if (!SELLER_TYPES.contains(org.getType()))
            throw new BusinessException("This organization type cannot list products or services");
        return create(org, r);
    }

    private ListingResponse create(Organization org, ListingRequest r) {
        MarketCategory cat = categoryService.load(r.getCategoryId());
        if (cat.getParent() == null) throw new BusinessException("Choose a category, not a group");
        if (!cat.isActive()) throw new BusinessException("This category is not open for listings");
        if (!cat.allows(org.getType()) && !UserContext.isAdmin()) {
            throw new ForbiddenOperationException(
                    "Your organization type cannot list in " + cat.getNameEn());
        }
        MarketListing l =
                MarketListing.builder()
                        .organization(org)
                        .category(cat)
                        .kind(cat.getKind())
                        .title(r.getTitle().trim())
                        .build();
        l.setSlug(uniqueSlug(org, r.getTitle()));
        apply(l, r, cat);
        MarketListing saved = listings.save(l);
        recordPrice(saved);
        if (Boolean.TRUE.equals(r.getPublish())) publish(saved);
        return toResponse(saved, true);
    }

    @Transactional
    public ListingResponse update(UUID id, ListingRequest r) {
        MarketListing l = load(id);
        requireManage(l);
        if (l.getStatus() == MarketListing.Status.ARCHIVED)
            throw new BusinessException("Archived listings cannot be edited");
        MarketCategory cat = l.getCategory();
        if (r.getCategoryId() != null && !r.getCategoryId().equals(cat.getId())) {
            cat = categoryService.load(r.getCategoryId());
            if (cat.getParent() == null)
                throw new BusinessException("Choose a category, not a group");
            if (!cat.allows(l.getOrganization().getType()) && !UserContext.isAdmin()) {
                throw new ForbiddenOperationException(
                        "Your organization type cannot list in " + cat.getNameEn());
            }
            l.setCategory(cat);
            l.setKind(cat.getKind());
        }
        if (r.getTitle() != null && !r.getTitle().isBlank()) l.setTitle(r.getTitle().trim());
        boolean priceChanged = apply(l, r, cat);
        MarketListing saved = listings.save(l);
        if (priceChanged) recordPrice(saved);
        if (Boolean.TRUE.equals(r.getPublish())
                && saved.getStatus() != MarketListing.Status.PUBLISHED) publish(saved);
        return toResponse(saved, true);
    }

    @Transactional
    public ListingResponse publish(UUID id) {
        MarketListing l = load(id);
        requireManage(l);
        publish(l);
        return toResponse(l, true);
    }

    /**
     * Admins publish straight away; so do sponsored partners (an approved organization with a
     * sponsorship running today). Everyone else goes to the admin review queue.
     */
    private void publish(MarketListing l) {
        validateForPublish(l);
        Organization org = l.getOrganization();
        boolean trusted = UserContext.isAdmin() || isSponsored(org);
        l.setStatus(trusted ? MarketListing.Status.PUBLISHED : MarketListing.Status.PENDING_REVIEW);
        if (trusted && l.getPublishedAt() == null) l.setPublishedAt(LocalDateTime.now());
        listings.save(l);
    }

    public boolean isSponsored(Organization org) {
        return org.getStatus() == Organization.OrganizationStatus.APPROVED
                && sponsorshipApplications
                        .findActiveApplication(org.getId(), LocalDateTime.now())
                        .isPresent();
    }

    @Transactional
    public ListingResponse pause(UUID id) {
        MarketListing l = load(id);
        requireManage(l);
        if (l.getStatus() == MarketListing.Status.PUBLISHED
                || l.getStatus() == MarketListing.Status.PENDING_REVIEW) {
            l.setStatus(MarketListing.Status.PAUSED);
            listings.save(l);
        }
        return toResponse(l, true);
    }

    @Transactional
    public void archive(UUID id) {
        MarketListing l = load(id);
        requireManage(l);
        l.setStatus(MarketListing.Status.ARCHIVED);
        listings.save(l);
    }

    @Transactional
    public int bulkPrice(BulkPriceRequest r) {
        Organization org = sellerOrganization();
        if (r.getIds() == null || r.getIds().isEmpty())
            throw new BusinessException("Select listings first");
        if (r.getPercent() == null && r.getUnitPrice() == null)
            throw new BusinessException("Give a percentage or a price");
        int n = 0;
        for (MarketListing l : listings.findAllById(r.getIds())) {
            if (!l.getOrganization().getId().equals(org.getId()) && !UserContext.isAdmin())
                continue;
            if (r.getPercent() != null) {
                BigDecimal factor = BigDecimal.ONE.add(r.getPercent().movePointLeft(2));
                if (l.getUnitPrice() != null)
                    l.setUnitPrice(scale(l.getUnitPrice().multiply(factor)));
                if (l.getPriceFrom() != null)
                    l.setPriceFrom(scale(l.getPriceFrom().multiply(factor)));
                if (l.getPriceTo() != null) l.setPriceTo(scale(l.getPriceTo().multiply(factor)));
            } else {
                if (r.getUnitPrice().signum() <= 0)
                    throw new BusinessException("Price must be positive");
                l.setUnitPrice(scale(r.getUnitPrice()));
                if (l.getPriceModel() == MarketListing.PriceModel.ON_REQUEST
                        || l.getPriceModel() == MarketListing.PriceModel.RANGE) {
                    l.setPriceModel(MarketListing.PriceModel.PER_UNIT);
                }
            }
            listings.save(l);
            recordPrice(l);
            n++;
        }
        return n;
    }

    @Transactional
    public ListingResponse addImages(UUID id, List<MultipartFile> files, List<String> captions) {
        MarketListing l = load(id);
        requireManage(l);
        if (files == null || files.isEmpty())
            throw new BusinessException("Choose at least one image");
        List<MediaAttachment> existing = l.photos();
        if (existing.size() + files.size() > MAX_IMAGES)
            throw new BusinessException("At most " + MAX_IMAGES + " images per listing");
        int next =
                existing.stream().mapToInt(MediaAttachment::getDisplayOrder).max().orElse(-1) + 1;
        for (int i = 0; i < files.size(); i++) {
            MultipartFile f = files.get(i);
            if (f.isEmpty()) continue;
            if (f.getSize() > MAX_FILE_SIZE)
                throw new BusinessException("Images are limited to 25 MB");
            String ct = f.getContentType();
            if (ct == null || !ct.startsWith("image/"))
                throw new BusinessException("Only images can be attached to a listing");
            String url = storage.save(f, "listings/" + id);
            MediaAttachment a =
                    MediaAttachment.builder()
                            .listing(l)
                            .imageUrl(url)
                            .contentType(ct)
                            .fileName(f.getOriginalFilename())
                            .caption(
                                    captions != null && i < captions.size()
                                            ? captions.get(i)
                                            : null)
                            .displayOrder(next + i)
                            .isPrimary(existing.isEmpty() && i == 0)
                            .mediaKind(MediaAttachment.MediaKind.IMAGE)
                            .build();
            l.getImages().add(a);
        }
        MarketListing saved = listings.save(l);
        return toResponse(saved, true);
    }

    @Transactional
    public ListingResponse removeImage(UUID id, UUID imageId) {
        MarketListing l = load(id);
        requireManage(l);
        MediaAttachment a =
                l.getImages().stream()
                        .filter(m -> m.getId().equals(imageId))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Image", imageId));
        l.getImages().remove(a);
        storage.deleteByUrl(a.getImageUrl());
        if (Boolean.TRUE.equals(a.getIsPrimary()))
            l.photos().stream().findFirst().ifPresent(p -> p.setIsPrimary(true));
        return toResponse(listings.save(l), true);
    }

    /**
     * Sample designs, drawings and brochures. Public like the listing itself: they are the seller's
     * portfolio, not a client's confidential file.
     */
    @Transactional
    public ListingResponse addDocuments(UUID id, List<MultipartFile> files, List<String> captions) {
        MarketListing l = load(id);
        requireManage(l);
        if (files == null || files.isEmpty())
            throw new BusinessException("Choose at least one file");
        List<MediaAttachment> existing = l.documents();
        if (existing.size() + files.size() > MAX_DOCUMENTS)
            throw new BusinessException("At most " + MAX_DOCUMENTS + " documents per listing");
        int next =
                existing.stream().mapToInt(MediaAttachment::getDisplayOrder).max().orElse(-1) + 1;
        for (int i = 0; i < files.size(); i++) {
            MultipartFile f = files.get(i);
            if (f.isEmpty()) continue;
            if (f.getSize() > MAX_FILE_SIZE)
                throw new BusinessException("Documents are limited to 25 MB");
            String name = Objects.requireNonNullElse(f.getOriginalFilename(), "");
            String ext =
                    name.contains(".")
                            ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)
                            : "";
            if (!DOCUMENT_EXTENSIONS.contains(ext)) {
                throw new BusinessException(
                        "Unsupported file type ."
                                + ext
                                + ". Use PDF, DWG, DXF, DWF, IFC, RVT, SKP, PLN, images or a ZIP");
            }
            String url = storage.save(f, "listings/" + id + "/documents");
            String caption =
                    captions != null
                                    && i < captions.size()
                                    && captions.get(i) != null
                                    && !captions.get(i).isBlank()
                            ? captions.get(i).trim()
                            : null;
            l.getImages()
                    .add(
                            MediaAttachment.builder()
                                    .listing(l)
                                    .imageUrl(url)
                                    .contentType(
                                            Objects.requireNonNullElse(
                                                    f.getContentType(), "application/octet-stream"))
                                    .fileName(name)
                                    .caption(caption)
                                    .displayOrder(next + i)
                                    .isPrimary(false)
                                    .mediaKind(MediaAttachment.MediaKind.DOCUMENT)
                                    .build());
        }
        return toResponse(listings.save(l), true);
    }

    @Transactional
    public ListingResponse removeDocument(UUID id, UUID documentId) {
        MarketListing l = load(id);
        requireManage(l);
        MediaAttachment a =
                l.documents().stream()
                        .filter(m -> m.getId().equals(documentId))
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("Document", documentId));
        l.getImages().remove(a);
        storage.deleteByUrl(a.getImageUrl());
        return toResponse(listings.save(l), true);
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public Page<ListingResponse> adminList(
            MarketListing.Status status, String q, int page, int size) {
        Specification<MarketListing> spec = Specification.where(null);
        if (status != null) spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), status));
        if (q != null && !q.isBlank()) spec = spec.and(MarketListingSpecs.text(q.trim()));
        return listings.findAll(
                        spec,
                        PageRequest.of(
                                page,
                                Math.min(size, 100),
                                Sort.by(Sort.Direction.DESC, "updatedAt")))
                .map(l -> toResponse(l, true));
    }

    @Transactional
    public ListingResponse approve(UUID id, ModerationRequest r) {
        MarketListing l = load(id);
        validateForPublish(l);
        l.setStatus(MarketListing.Status.PUBLISHED);
        if (l.getPublishedAt() == null) l.setPublishedAt(LocalDateTime.now());
        if (r != null && r.getFeatured() != null) l.setFeatured(r.getFeatured());
        return toResponse(listings.save(l), true);
    }

    @Transactional
    public ListingResponse reject(UUID id, ModerationRequest r) {
        MarketListing l = load(id);
        l.setStatus(MarketListing.Status.DRAFT);
        return toResponse(listings.save(l), true);
    }

    @Transactional
    public ListingResponse feature(UUID id, boolean featured) {
        MarketListing l = load(id);
        l.setFeatured(featured);
        return toResponse(listings.save(l), true);
    }

    // ------------------------------------------------------------------ internals

    public MarketListing load(UUID id) {
        return listings.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Listing", id));
    }

    private boolean canManage(MarketListing l) {
        if (UserContext.isAdmin()) return true;
        return UserContext.getCurrentUserOrganizationId()
                .map(o -> o.equals(l.getOrganization().getId()))
                .orElse(false);
    }

    private void requireManage(MarketListing l) {
        if (!canManage(l))
            throw new ForbiddenOperationException("This listing belongs to another organization");
    }

    /** Applies editable fields; returns true when the price changed. */
    private boolean apply(MarketListing l, ListingRequest r, MarketCategory cat) {
        BigDecimal before =
                Objects.requireNonNullElse(l.getUnitPrice(), BigDecimal.ZERO)
                        .add(Objects.requireNonNullElse(l.getPriceFrom(), BigDecimal.ZERO))
                        .add(Objects.requireNonNullElse(l.getPriceTo(), BigDecimal.ZERO));
        if (r.getDescriptionEn() != null) l.setDescriptionEn(r.getDescriptionEn().trim());
        if (r.getDescriptionAm() != null) l.setDescriptionAm(r.getDescriptionAm().trim());
        if (r.getPriceModel() != null) l.setPriceModel(r.getPriceModel());
        if (r.getUnitPrice() != null) l.setUnitPrice(scale(r.getUnitPrice()));
        if (r.getPriceFrom() != null) l.setPriceFrom(scale(r.getPriceFrom()));
        if (r.getPriceTo() != null) l.setPriceTo(scale(r.getPriceTo()));
        if (r.getCurrency() != null && !r.getCurrency().isBlank())
            l.setCurrency(r.getCurrency().trim().toUpperCase(Locale.ROOT));
        if (r.getUnit() != null)
            l.setUnit(r.getUnit().isBlank() ? cat.getBaseUnit() : r.getUnit().trim());
        if (l.getUnit() == null) l.setUnit(cat.getBaseUnit());
        if (r.getVatInclusive() != null) l.setVatInclusive(r.getVatInclusive());
        if (r.getMinOrderQty() != null) l.setMinOrderQty(r.getMinOrderQty());
        if (r.getStockQty() != null) l.setStockQty(r.getStockQty());
        if (r.getLeadTimeDays() != null) l.setLeadTimeDays(r.getLeadTimeDays());
        if (r.getDeliveryFee() != null && r.getDeliveryFee().signum() >= 0)
            l.setDeliveryFee(scale(r.getDeliveryFee()));
        if (r.getDeliveryDays() != null && r.getDeliveryDays() >= 0)
            l.setDeliveryDays(r.getDeliveryDays());
        if (r.getDeliveryAreas() != null)
            l.setDeliveryAreas(
                    r.getDeliveryAreas().stream()
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .collect(Collectors.joining(",")));
        if (r.getServiceArea() != null) l.setServiceArea(r.getServiceArea().trim());
        if (r.getBrand() != null) l.setBrand(r.getBrand().trim());
        if (r.getScopeOfWork() != null) l.setScopeOfWork(blankToNull(r.getScopeOfWork()));
        if (r.getDeliverables() != null) l.setDeliverables(blankToNull(r.getDeliverables()));
        if (r.getProfessionalLicence() != null)
            l.setProfessionalLicence(blankToNull(r.getProfessionalLicence()));
        if (r.getYearsExperience() != null)
            l.setYearsExperience(r.getYearsExperience() < 0 ? null : r.getYearsExperience());
        if (r.getPortfolioUrl() != null) l.setPortfolioUrl(blankToNull(r.getPortfolioUrl()));
        if (r.getAttributes() != null) applyAttributes(l, r.getAttributes(), cat);
        for (BigDecimal p :
                List.of(
                        Objects.requireNonNullElse(l.getUnitPrice(), BigDecimal.ONE),
                        Objects.requireNonNullElse(l.getPriceFrom(), BigDecimal.ONE),
                        Objects.requireNonNullElse(l.getPriceTo(), BigDecimal.ONE))) {
            if (p.signum() <= 0) throw new BusinessException("Prices must be positive");
        }
        if (l.getPriceFrom() != null
                && l.getPriceTo() != null
                && l.getPriceFrom().compareTo(l.getPriceTo()) > 0) {
            throw new BusinessException("Price range is reversed");
        }
        BigDecimal after =
                Objects.requireNonNullElse(l.getUnitPrice(), BigDecimal.ZERO)
                        .add(Objects.requireNonNullElse(l.getPriceFrom(), BigDecimal.ZERO))
                        .add(Objects.requireNonNullElse(l.getPriceTo(), BigDecimal.ZERO));
        return before.compareTo(after) != 0;
    }

    private static String blankToNull(String v) {
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private void applyAttributes(MarketListing l, Map<String, Object> values, MarketCategory cat) {
        Map<String, AttributeDef> schema =
                categoryService.schemaOf(cat).stream()
                        .collect(
                                Collectors.toMap(
                                        AttributeDef::getKey,
                                        d -> d,
                                        (a, b) -> a,
                                        LinkedHashMap::new));
        Map<String, MarketListingAttribute> current =
                l.getAttributes().stream()
                        .collect(Collectors.toMap(MarketListingAttribute::getAttrKey, a -> a));
        for (Map.Entry<String, Object> e : values.entrySet()) {
            AttributeDef def = schema.get(e.getKey());
            if (def == null) continue; // unknown keys are dropped silently
            Object v = e.getValue();
            String text = v == null ? null : String.valueOf(v).trim();
            if (text == null || text.isEmpty()) {
                MarketListingAttribute gone = current.remove(e.getKey());
                if (gone != null) l.getAttributes().remove(gone);
                continue;
            }
            BigDecimal num = null;
            switch (def.getType()) {
                case NUMBER -> {
                    try {
                        num = new BigDecimal(text);
                    } catch (NumberFormatException ex) {
                        throw new BusinessException(def.getLabelEn() + " must be a number");
                    }
                }
                case ENUM -> {
                    final String chosen = text;
                    if (def.getOptions() != null
                            && !def.getOptions().isEmpty()
                            && def.getOptions().stream()
                                    .noneMatch(o -> o.equalsIgnoreCase(chosen))) {
                        throw new BusinessException(
                                def.getLabelEn()
                                        + " must be one of "
                                        + String.join(", ", def.getOptions()));
                    }
                }
                case BOOLEAN -> text =
                        String.valueOf(Boolean.parseBoolean(text) || "yes".equalsIgnoreCase(text));
                default -> {}
            }
            if (text.length() > 500) throw new BusinessException(def.getLabelEn() + " is too long");
            MarketListingAttribute a = current.get(e.getKey());
            if (a == null) {
                a = MarketListingAttribute.builder().listing(l).attrKey(e.getKey()).build();
                l.getAttributes().add(a);
            }
            a.setValueText(text);
            a.setValueNumber(num);
        }
    }

    private void validateForPublish(MarketListing l) {
        if (l.getTitle() == null || l.getTitle().isBlank())
            throw new BusinessException("A title is required");
        switch (l.getPriceModel()) {
            case FIXED, PER_UNIT -> {
                if (l.getUnitPrice() == null)
                    throw new BusinessException("A price is required, or choose 'on request'");
            }
            case RANGE -> {
                if (l.getPriceFrom() == null || l.getPriceTo() == null)
                    throw new BusinessException("A price range needs both ends");
            }
            default -> {}
        }
        List<AttributeDef> schema = categoryService.schemaOf(l.getCategory());
        for (AttributeDef d : schema) {
            if (d.isRequired()
                    && l.getAttributes().stream()
                            .noneMatch(a -> a.getAttrKey().equals(d.getKey()))) {
                throw new BusinessException(d.getLabelEn() + " is required for this category");
            }
        }
    }

    private void recordPrice(MarketListing l) {
        priceHistory.save(
                MarketListingPriceHistory.builder()
                        .listing(l)
                        .unitPrice(l.getUnitPrice())
                        .priceFrom(l.getPriceFrom())
                        .priceTo(l.getPriceTo())
                        .currency(l.getCurrency())
                        .recordedAt(LocalDateTime.now())
                        .build());
    }

    private String uniqueSlug(Organization org, String title) {
        String base = MarketCategoryService.slugOf(title);
        if (base.isEmpty()) base = "listing";
        if (base.length() > 120) base = base.substring(0, 120);
        String orgPart = MarketCategoryService.slugOf(org.getName());
        if (orgPart.length() > 24) orgPart = orgPart.substring(0, 24);
        String candidate = base + "-" + orgPart;
        int i = 2;
        while (listings.existsBySlug(candidate)) candidate = base + "-" + orgPart + "-" + (i++);
        return candidate;
    }

    private static BigDecimal scale(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ mapping

    public ListingResponse toResponse(MarketListing l, boolean full) {
        Organization o = l.getOrganization();
        MarketCategory c = l.getCategory();
        Map<String, Object> attrs = new LinkedHashMap<>();
        for (MarketListingAttribute a : l.getAttributes())
            attrs.put(
                    a.getAttrKey(),
                    a.getValueNumber() != null ? a.getValueNumber() : a.getValueText());
        List<ImageResponse> images =
                l.photos().stream()
                        .map(
                                m ->
                                        ImageResponse.builder()
                                                .id(m.getId())
                                                .imageUrl(m.getImageUrl())
                                                .caption(m.getCaption())
                                                .displayOrder(m.getDisplayOrder())
                                                .isPrimary(m.getIsPrimary())
                                                .build())
                        .toList();
        List<DocumentResponse> documents =
                full
                        ? l.documents().stream()
                                .map(
                                        m ->
                                                DocumentResponse.builder()
                                                        .id(m.getId())
                                                        .url(m.getImageUrl())
                                                        .fileName(m.getFileName())
                                                        .caption(m.getCaption())
                                                        .contentType(m.getContentType())
                                                        .displayOrder(m.getDisplayOrder())
                                                        .build())
                                .toList()
                        : List.of();
        return ListingResponse.builder()
                .id(l.getId())
                .slug(l.getSlug())
                .kind(l.getKind())
                .categoryId(c.getId())
                .categorySlug(c.getSlug())
                .categoryNameEn(c.getNameEn())
                .categoryNameAm(c.getNameAm())
                .baseUnit(c.getBaseUnit())
                .title(l.getTitle())
                .descriptionEn(full ? l.getDescriptionEn() : excerpt(l.getDescriptionEn()))
                .descriptionAm(full ? l.getDescriptionAm() : excerpt(l.getDescriptionAm()))
                .priceModel(l.getPriceModel())
                .unitPrice(l.getUnitPrice())
                .priceFrom(l.getPriceFrom())
                .priceTo(l.getPriceTo())
                .currency(l.getCurrency())
                .unit(l.getUnit())
                .vatInclusive(l.isVatInclusive())
                .minOrderQty(l.getMinOrderQty())
                .stockQty(l.getStockQty())
                .leadTimeDays(l.getLeadTimeDays())
                .deliveryFee(l.getDeliveryFee())
                .deliveryDays(l.getDeliveryDays())
                .deliveryAreas(
                        l.getDeliveryAreas() == null || l.getDeliveryAreas().isBlank()
                                ? List.of()
                                : Arrays.stream(l.getDeliveryAreas().split(","))
                                        .map(String::trim)
                                        .toList())
                .serviceArea(l.getServiceArea())
                .brand(l.getBrand())
                .status(l.getStatus())
                .featured(l.isFeatured())
                .sample(o.isSample())
                .viewCount(l.getViewCount())
                .enquiryCount(l.getEnquiryCount())
                .ratingAvg(l.getRatingAvg())
                .ratingCount(l.getRatingCount())
                .attributes(attrs)
                .images(full ? images : images.stream().limit(1).toList())
                .documents(documents)
                .scopeOfWork(l.getScopeOfWork())
                .deliverables(l.getDeliverables())
                .professionalLicence(l.getProfessionalLicence())
                .yearsExperience(l.getYearsExperience())
                .portfolioUrl(l.getPortfolioUrl())
                .seller(seller(o))
                .returnPolicy(returnPolicyOf(o))
                .publishedAt(l.getPublishedAt())
                .createdAt(l.getCreatedAt())
                .updatedAt(l.getUpdatedAt())
                .build();
    }

    public SellerSummary sellerSummary(Organization o) {
        return seller(o);
    }

    private SellerSummary seller(Organization o) {
        String logo = null;
        for (MediaAttachment a : media.findByOrganizationIdOrderByDisplayOrderAsc(o.getId())) {
            if (a.isApproved()
                    && (a.getMediaKind() == MediaAttachment.MediaKind.LOGO
                            || Boolean.TRUE.equals(a.getIsPrimary()))) {
                logo =
                        a.hasFileData()
                                ? "/api/v1/organizations/"
                                        + o.getId()
                                        + "/media/"
                                        + a.getId()
                                        + "/file"
                                : a.getImageUrl();
                break;
            }
        }
        return SellerSummary.builder()
                .id(o.getId())
                .name(o.getName())
                .type(o.getType())
                .city(o.getCity())
                .logoUrl(logo)
                .verified(o.isVerified())
                .verificationLevel(
                        o.getVerificationLevel() != null ? o.getVerificationLevel().name() : null)
                .sample(o.isSample())
                .averageRating(reviews.getAverageRatingForOrganization(o.getId()))
                .reviewCount(reviews.getReviewCountForOrganization(o.getId()))
                .build();
    }

    private static String excerpt(String s) {
        if (s == null) return null;
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= 160 ? t : t.substring(0, 157) + "…";
    }
}
