package com.housingplatform.property.dto;

import java.nio.file.Path;

/** A file ready to stream. */
public record DocumentFile(Path path, String fileName, String contentType, long size) {}
