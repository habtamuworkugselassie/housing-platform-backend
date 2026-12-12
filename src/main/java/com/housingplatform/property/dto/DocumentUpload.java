package com.housingplatform.property.dto;

import com.housingplatform.property.domain.PropertyDocument;
import java.time.LocalDate;

public record DocumentUpload(
        PropertyDocument.DocumentType type,
        String documentNumber,
        String issuingAuthority,
        LocalDate issuedOn,
        String description) {}
