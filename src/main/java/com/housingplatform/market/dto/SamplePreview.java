package com.housingplatform.market.dto;

import java.util.List;

/**
 * What removing the sample data would do: the counts it deletes and the sample records it keeps
 * because a real customer has submitted something against them.
 */
public record SamplePreview(SampleDataSummary willRemove, List<Kept> kept) {

    /** A sample record that stays, and why. */
    public record Kept(String kind, String name, String reason) {}
}
