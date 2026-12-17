package com.housingplatform.moderation.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResolveContentReportRequest {
    /** What was done about it (removed, edited, nothing wrong found...). */
    @Size(max = 2000)
    private String note;
}
