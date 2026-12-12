package com.housingplatform.outreach.dto;

/** A file uploaded for the contact, attached as-is. */
public record MailUpload(String name, byte[] data, String contentType) {}
