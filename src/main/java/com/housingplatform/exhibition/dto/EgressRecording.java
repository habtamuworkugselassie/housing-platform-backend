package com.housingplatform.exhibition.dto;

/** Handle for a started file recording: the egress id to stop it, and the output filename. */
public record EgressRecording(String egressId, String filename) {}
