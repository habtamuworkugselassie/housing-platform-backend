package com.housingplatform.construction.dto;

import java.util.UUID;

/** A person of the project's company who can be added to its team. */
public record TeamCandidate(UUID userId, String name, String email) {}
