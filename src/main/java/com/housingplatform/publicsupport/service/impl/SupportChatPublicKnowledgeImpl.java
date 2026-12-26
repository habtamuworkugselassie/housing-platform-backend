package com.housingplatform.publicsupport.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.dto.ListingSearchFilters;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.market.dto.TenderBoardFilters;
import com.housingplatform.market.dto.TenderDtos.TenderResponse;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.TenderService;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.dto.BuildingResponse;
import com.housingplatform.property.service.BuildingService;
import com.housingplatform.publicsupport.service.SupportChatPublicKnowledge;
import com.housingplatform.shared.seo.PublicPaths;
import com.housingplatform.shared.service.ExpoDates;
import com.housingplatform.shared.service.ExpoDatesService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * See {@link SupportChatPublicKnowledge}. Every read goes through the service behind a public page
 * (the buildings search, the marketplace search, the tender board), so the agent sees what a
 * visitor sees and nothing more. Names of levels, statuses and directory categories are read from
 * the code that owns them, never listed here.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SupportChatPublicKnowledgeImpl implements SupportChatPublicKnowledge {

    /** A word shorter than this matches too much ("in", "the", "for"). */
    private static final int MIN_WORD = 4;

    private static final int MAX_WORDS = 4;

    private final ExpoDatesService expoDates;
    private final BuildingService buildings;
    private final MarketListingService listings;
    private final TenderService tenders;

    @Value("${app.support-chat.rag-max-buildings:6}")
    private int maxBuildings;

    @Value("${app.support-chat.rag-max-listings:6}")
    private int maxListings;

    @Value("${app.support-chat.rag-max-tenders:5}")
    private int maxTenders;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Override
    @Transactional(readOnly = true)
    public String standingFacts() {
        StringBuilder sb = new StringBuilder();
        section(sb, this::expo);
        section(sb, this::verification);
        section(sb, this::addresses);
        return sb.toString();
    }

    @Override
    @Transactional(readOnly = true)
    public String matching(String userMessage) {
        List<String> words =
                SupportChatRagContextServiceImpl.extractSearchTokens(userMessage).stream()
                        .filter(w -> w.length() >= MIN_WORD)
                        .limit(MAX_WORDS)
                        .toList();
        StringBuilder sb = new StringBuilder();
        section(sb, () -> buildings(words));
        section(sb, () -> listings(words));
        section(sb, () -> tenders(words));
        return sb.toString();
    }

    /** One source failing (a table missing in a test, a service down) leaves the others. */
    private void section(StringBuilder sb, Supplier<String> source) {
        try {
            String text = source.get();
            if (StringUtils.hasText(text)) {
                sb.append(text.trim()).append("\n\n");
            }
        } catch (RuntimeException e) {
            log.warn("Support chat knowledge source failed: {}", e.getMessage());
        }
    }

    // ---------------------------------------------------------------- standing facts

    /** The Expo's dates, in every written form the site uses, from the setting an admin edits. */
    private String expo() {
        ExpoDates dates = expoDates.current();
        if (dates == null) {
            return "";
        }
        return "EXPO (Ethio Build Connect Expo; the dates are set by the organizers and may change):\n"
                + "- dates="
                + dates.dates()
                + "\n- ethiopian_calendar="
                + dates.ethiopianDates()
                + "\n- dates_in_amharic="
                + dates.datesAm()
                + "\n- ethiopian_calendar_in_amharic="
                + dates.ethiopianDatesAm();
    }

    /** The levels a company and a property can carry, as the platform names them. */
    private String verification() {
        return "VERIFICATION (shown as a badge on a company's and a property's page; the values the"
                + " platform uses):\n"
                + "- company_levels_lowest_first="
                + names(Organization.VerificationLevel.values())
                + "\n- property_statuses="
                + names(Property.VerificationStatus.values());
    }

    private static String names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.joining(", "));
    }

    /** Where the public pages are, from the one place that builds their addresses. */
    private String addresses() {
        String directory =
                PublicPaths.DIRECTORY.keySet().stream()
                        .map(key -> "/directory/" + key)
                        .collect(Collectors.joining(", "));
        return "SITE_ADDRESSES (the public pages; give these, never one that is not listed):\n"
                + "- properties_and_buildings="
                + base()
                + PublicPaths.PROPERTIES
                + "\n- company_directory="
                + base()
                + "/directory ("
                + directory
                + ")";
    }

    // ---------------------------------------------------------------- matching records

    private String buildings(List<String> words) {
        Map<UUID, BuildingResponse> found = new LinkedHashMap<>();
        for (String word : words) {
            collect(found, buildings.searchBuildings(null, null, null, null, word, maxBuildings));
            collect(found, buildings.searchBuildings(null, word, null, null, null, maxBuildings));
        }
        if (found.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("BUILDINGS:\n");
        found.values().stream()
                .limit(maxBuildings)
                .forEach(
                        b -> {
                            sb.append("- ").append(cut(b.getName(), 120));
                            field(sb, "city", b.getCity());
                            field(sb, "address", cut(b.getAddress(), 80));
                            field(sb, "type", b.getBuildingType());
                            field(sb, "status", b.getStatus());
                            field(sb, "units", b.getTotalUnits());
                            field(sb, "floors", b.getTotalFloors());
                            field(sb, "built_percent", b.getConstructionPercentage());
                            field(sb, "company", b.getRealEstateCompanyName());
                            field(sb, "url", base() + PublicPaths.building(b.getId()));
                            sb.append("\n");
                        });
        return sb.toString();
    }

    private void collect(Map<UUID, BuildingResponse> into, List<BuildingResponse> rows) {
        if (rows != null) {
            rows.forEach(b -> into.putIfAbsent(b.getId(), b));
        }
    }

    private String listings(List<String> words) {
        Map<UUID, ListingResponse> found =
                search(
                        words,
                        word ->
                                listings.search(
                                                new ListingSearchFilters(
                                                        null, null, word, null, null, null, null,
                                                        null, null, Map.of(), null),
                                                0,
                                                maxListings)
                                        .getContent(),
                        ListingResponse::getId);
        if (found.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("PRODUCTS_AND_SERVICES (the marketplace):\n");
        found.values().stream()
                .limit(maxListings)
                .forEach(
                        l -> {
                            sb.append("- ").append(cut(l.getTitle(), 120));
                            field(sb, "kind", l.getKind());
                            field(sb, "category", l.getCategoryNameEn());
                            if (l.getUnitPrice() != null) {
                                field(sb, "price", price(l.getUnitPrice(), l.getCurrency()));
                            } else if (l.getPriceFrom() != null) {
                                field(sb, "price_from", price(l.getPriceFrom(), l.getCurrency()));
                            }
                            field(sb, "unit", l.getUnit());
                            field(sb, "brand", l.getBrand());
                            field(sb, "service_area", l.getServiceArea());
                            sb.append("\n");
                        });
        return sb.toString();
    }

    private String tenders(List<String> words) {
        Map<UUID, TenderResponse> found =
                search(
                        words,
                        word ->
                                tenders.board(
                                                new TenderBoardFilters(
                                                        null, null, word, Tender.Status.OPEN),
                                                0,
                                                maxTenders)
                                        .getContent(),
                        TenderResponse::getId);
        if (found.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("OPEN_TENDERS:\n");
        found.values().stream()
                .limit(maxTenders)
                .forEach(
                        t -> {
                            sb.append("- ").append(cut(t.getTitle(), 120));
                            field(sb, "reference", t.getReference());
                            field(sb, "category", t.getCategoryNameEn());
                            field(sb, "region", t.getRegion());
                            field(sb, "submission_deadline", t.getSubmissionDeadline());
                            sb.append("\n");
                        });
        return sb.toString();
    }

    private static <T> Map<UUID, T> search(
            List<String> words, Function<String, List<T>> source, Function<T, UUID> id) {
        Map<UUID, T> found = new LinkedHashMap<>();
        for (String word : words) {
            List<T> rows = source.apply(word);
            if (rows != null) {
                new ArrayList<>(rows).forEach(r -> found.putIfAbsent(id.apply(r), r));
            }
        }
        return found;
    }

    private static void field(StringBuilder sb, String name, Object value) {
        if (value != null && StringUtils.hasText(value.toString())) {
            sb.append(" | ").append(name).append("=").append(value);
        }
    }

    private static String price(java.math.BigDecimal amount, String currency) {
        return amount.stripTrailingZeros().toPlainString()
                + (StringUtils.hasText(currency) ? " " + currency : "");
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    private String base() {
        return frontendBaseUrl == null ? "" : frontendBaseUrl.trim().replaceAll("/+$", "");
    }
}
