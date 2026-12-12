package com.housingplatform.shared.dto;

public record MailAttachment(String filename, byte[] content, String contentType) {}
