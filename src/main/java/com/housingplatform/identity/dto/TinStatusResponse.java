package com.housingplatform.identity.dto;

import java.util.List;

/**
 * Where a company's TIN stands: the one in force, whether it can still be typed over or needs a
 * request, the request that waits, and every request made before.
 */
public record TinStatusResponse(
        String tin, boolean locked, TinChangeResponse pending, List<TinChangeResponse> history) {}
