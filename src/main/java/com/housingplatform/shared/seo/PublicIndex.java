package com.housingplatform.shared.seo;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.MarketCategory;
import com.housingplatform.shared.dto.IndexItem;
import java.util.Collection;
import java.util.List;

/**
 * The newest public records of each kind, as (label, URL path) pairs, for the crawler version of
 * the list pages. The visibility rules are the ones the sitemap and the public API apply: approved
 * organizations only, available properties, published listings, public tenders that are past draft.
 */
public interface PublicIndex {

    List<IndexItem> organizations(Collection<Organization.OrganizationType> types);

    List<IndexItem> listings(MarketCategory.Kind kind);

    List<IndexItem> tenders();

    List<IndexItem> properties();

    List<IndexItem> buildings();

    /** What one company offers: its properties, buildings and marketplace listings. */
    List<IndexItem> ofCompany(java.util.UUID organizationId);
}
