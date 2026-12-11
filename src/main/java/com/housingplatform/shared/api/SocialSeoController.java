package com.housingplatform.shared.api;

import com.housingplatform.identity.dto.OrganizationResponse;
import com.housingplatform.identity.service.OrganizationService;
import com.housingplatform.property.dto.BuildingResponse;
import com.housingplatform.property.dto.PropertyResponse;
import com.housingplatform.property.service.BuildingService;
import com.housingplatform.property.service.PropertyService;
import com.housingplatform.market.dto.MarketDtos.ListingResponse;
import com.housingplatform.market.dto.TenderDtos.TenderResponse;
import com.housingplatform.market.service.MarketListingService;
import com.housingplatform.market.service.TenderService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Controller to serve dynamic Open Graph HTML exclusively for Social Media bots */
@RestController
@RequestMapping("/seo-proxy")
public class SocialSeoController {

  private final PropertyService propertyService;
  private final BuildingService buildingService;
  private final OrganizationService organizationService;
  private final MarketListingService listingService;
  private final TenderService tenderService;

  private static final String BASE_URL = "https://ethiobuildconnect.et";
  private static final String DEFAULT_IMG = BASE_URL + "/ethio-build-connect-mark.png";

  public SocialSeoController(
      PropertyService propertyService,
      BuildingService buildingService,
      OrganizationService organizationService,
      MarketListingService listingService,
      TenderService tenderService) {
    this.listingService = listingService;
    this.tenderService = tenderService;
    this.propertyService = propertyService;
    this.buildingService = buildingService;
    this.organizationService = organizationService;
  }

  @GetMapping(value = "/properties/{id}", produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> getPropertySeo(@PathVariable UUID id) {
    try {
      PropertyResponse p = propertyService.getPropertyById(id);
      String title = p.getTitle() != null ? p.getTitle() : "Ethio Build Connect Property";
      String titleFull = title + " | Ethio Build Connect";
      String desc =
          p.getDescription() != null ? p.getDescription() : "View details on Ethio Build Connect.";

      String imageUrl = DEFAULT_IMG;
      if (p.getImages() != null && !p.getImages().isEmpty()) {
        if (p.getImages().get(0) != null && p.getImages().get(0).getImageUrl() != null) {
          imageUrl = p.getImages().get(0).getImageUrl();
        }
      }
      if (!imageUrl.startsWith("http")) {
        imageUrl = BASE_URL + imageUrl;
      }

      return ResponseEntity.ok(
          buildHtml(titleFull, desc, imageUrl, BASE_URL + "/properties/" + id));
    } catch (Exception e) {
      return fallbackHtml();
    }
  }

  @GetMapping(value = "/buildings/{id}", produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> getBuildingSeo(@PathVariable UUID id) {
    try {
      BuildingResponse b = buildingService.getBuildingById(id);
      String title = b.getName() != null ? b.getName() : "Building details";
      String desc =
          b.getDescription() != null
              ? b.getDescription()
              : "Building details on Ethio Build Connect.";

      return ResponseEntity.ok(
          buildHtml(
              title + " | Ethio Build Connect", desc, DEFAULT_IMG, BASE_URL + "/buildings/" + id));
    } catch (Exception e) {
      return fallbackHtml();
    }
  }

  @GetMapping(value = "/organizations/{id}", produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> getOrganizationSeo(@PathVariable UUID id) {
    try {
      OrganizationResponse org = organizationService.getOrganizationById(id);
      String title = org.getName() != null ? org.getName() : "Organization";
      String desc =
          org.getDescription() != null
              ? org.getDescription()
              : "Organization details on Ethio Build Connect.";

      String logoUrl = org.getLogoUrl() != null ? org.getLogoUrl() : DEFAULT_IMG;
      if (!logoUrl.startsWith("http")) {
        logoUrl = BASE_URL + logoUrl;
      }

      return ResponseEntity.ok(
          buildHtml(
              title + " | Ethio Build Connect", desc, logoUrl, BASE_URL + "/organizations/" + id));
    } catch (Exception e) {
      return fallbackHtml();
    }
  }

  /** Product and service pages: the listing as plain HTML for search engines. */
  @GetMapping(value = "/marketplace/listings/{slug}", produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> getListingSeo(@PathVariable String slug) {
    try {
      ListingResponse l = listingService.seoDetail(slug);
      String desc = l.getDescriptionEn() != null && !l.getDescriptionEn().isBlank() ? l.getDescriptionEn() : l.getTitle() + " on Ethio Build Connect.";
      List<String> facts = new ArrayList<>();
      if (l.getCategoryNameEn() != null) facts.add("Category: " + l.getCategoryNameEn());
      if (l.getSeller() != null && l.getSeller().getName() != null) facts.add("Seller: " + l.getSeller().getName());
      if (l.getUnitPrice() != null) {
        facts.add("Price: " + l.getUnitPrice().stripTrailingZeros().toPlainString() + " " + l.getCurrency() + (l.getUnit() != null ? " per " + l.getUnit() : "") + (l.isVatInclusive() ? " (VAT included)" : " (excluding VAT)"));
      } else if (l.getPriceFrom() != null) {
        facts.add("Price from " + l.getPriceFrom().stripTrailingZeros().toPlainString() + " " + l.getCurrency() + (l.getUnit() != null ? " per " + l.getUnit() : ""));
      }
      if (l.getDeliveryAreas() != null && !l.getDeliveryAreas().isEmpty()) facts.add("Delivers to: " + String.join(", ", l.getDeliveryAreas()));
      if (l.getServiceArea() != null) facts.add("Service area: " + l.getServiceArea());
      String image = DEFAULT_IMG;
      if (l.getImages() != null && !l.getImages().isEmpty() && l.getImages().get(0).getImageUrl() != null) {
        image = l.getImages().get(0).getImageUrl();
        if (!image.startsWith("http")) image = BASE_URL + image;
      }
      return ResponseEntity.ok(buildHtml(l.getTitle() + " | Ethio Build Connect", desc, image, BASE_URL + "/marketplace/listings/" + slug, facts));
    } catch (Exception e) {
      return notFoundHtml();
    }
  }

  /** Open tenders as plain HTML for search engines. */
  @GetMapping(value = "/marketplace/tenders/{reference}", produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> getTenderSeo(@PathVariable String reference) {
    try {
      TenderResponse t = tenderService.seoDetail(reference);
      String desc = t.getScopeEn() != null && !t.getScopeEn().isBlank() ? t.getScopeEn() : t.getTitle();
      List<String> facts = new ArrayList<>();
      facts.add("Reference: " + t.getReference());
      if (t.getCategoryNameEn() != null) facts.add("Category: " + t.getCategoryNameEn());
      if (t.getSiteLocation() != null) facts.add("Site: " + t.getSiteLocation());
      if (t.getDeveloper() != null && t.getDeveloper().getName() != null) facts.add("Developer: " + t.getDeveloper().getName());
      if (t.isBudgetVisible() && t.getBudgetMin() != null && t.getBudgetMax() != null) {
        facts.add("Budget: " + t.getBudgetMin().toPlainString() + " to " + t.getBudgetMax().toPlainString() + " " + t.getCurrency());
      }
      return ResponseEntity.ok(buildHtml(t.getTitle() + " | Ethio Build Connect Tenders", desc, DEFAULT_IMG, BASE_URL + "/marketplace/tenders/" + reference, facts));
    } catch (Exception e) {
      return notFoundHtml();
    }
  }

  private ResponseEntity<String> notFoundHtml() {
    return ResponseEntity.status(404).contentType(MediaType.TEXT_HTML).body("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"robots\" content=\"noindex\"><title>Not found</title></head><body><h1>Not found</h1></body></html>");
  }

  private ResponseEntity<String> fallbackHtml() {
    return ResponseEntity.ok(
        buildHtml("Ethio Build Connect", "Find Real Estate in Ethiopia", DEFAULT_IMG, BASE_URL));
  }

  private String buildHtml(String title, String description, String imageUrl, String url) {
    return buildHtml(title, description, imageUrl, url, List.of());
  }

  private String buildHtml(String title, String description, String imageUrl, String url, List<String> facts) {
    // We output minimal HTML with OG tags for bots
    // Max description length to avoid parsing issues
    String fullText = description == null ? "" : description.length() > 2000 ? description.substring(0, 1997) + "..." : description;
    if (description != null && description.length() > 200) {
      description = description.substring(0, 197) + "...";
    }

    return "<!DOCTYPE html>\n"
        + "<html lang=\"en\">\n"
        + "<head>\n"
        + "    <meta charset=\"utf-8\">\n"
        + "    <meta name=\"robots\" content=\"index, follow, max-image-preview:large\">\n"
        + "    <link rel=\"canonical\" href=\""
        + escape(url)
        + "\">\n"
        + "    <title>"
        + escape(title)
        + "</title>\n"
        + "    <meta name=\"description\" content=\""
        + escape(description)
        + "\">\n"
        + "    <meta property=\"og:type\" content=\"website\">\n"
        + "    <meta property=\"og:title\" content=\""
        + escape(title)
        + "\">\n"
        + "    <meta property=\"og:description\" content=\""
        + escape(description)
        + "\">\n"
        + "    <meta property=\"og:image\" content=\""
        + escape(imageUrl)
        + "\">\n"
        + "    <meta property=\"og:url\" content=\""
        + escape(url)
        + "\">\n"
        + "    <meta name=\"twitter:card\" content=\"summary_large_image\">\n"
        + "</head>\n"
        + "<body>\n"
        + "    <h1>"
        + escape(title)
        + "</h1>\n"
        + "    <p>"
        + escape(fullText)
        + "</p>\n"
        + factsHtml(facts)
        + "    <p><a href=\"" + BASE_URL + "/\">Ethio Build Connect</a></p>\n"
        + "    <img src=\""
        + escape(imageUrl)
        + "\" alt=\"Preview Image\">\n"
        + "</body>\n"
        + "</html>";
  }

  private String factsHtml(List<String> facts) {
    if (facts == null || facts.isEmpty()) return "";
    StringBuilder b = new StringBuilder("    <ul>\n");
    for (String f : facts) b.append("        <li>").append(escape(f)).append("</li>\n");
    return b.append("    </ul>\n").toString();
  }

  private String escape(String text) {
    if (text == null) return "";
    return text.replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
  }
}
