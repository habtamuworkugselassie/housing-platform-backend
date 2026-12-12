package com.housingplatform.outreach.dto;

import java.time.LocalDateTime;

public record MailReply(String from, LocalDateTime receivedAt, String text) {}
