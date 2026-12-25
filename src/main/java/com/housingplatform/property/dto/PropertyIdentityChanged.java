package com.housingplatform.property.dto;

import java.util.UUID;

/**
 * A listing's address, unit, building or seller was changed: what its verification rested on is no
 * longer what is listed, so a verified case is reviewed again.
 */
public record PropertyIdentityChanged(UUID propertyId, String what) {}
