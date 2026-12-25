package com.housingplatform.identity.dto;

import java.util.List;

/**
 * Which of the company's documents were written from its eTrade record, and which eTrade cannot
 * give (they come from the tax authority and are uploaded by the company).
 */
public record EtradeDocumentsResponse(List<String> added, List<String> notOnEtrade) {}
