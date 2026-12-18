package com.housingplatform.moderation.dto;

import com.housingplatform.moderation.domain.ContentReport;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ContentReportRequest {

    @NotNull(message = "What is being reported is required")
    private ContentReport.TargetType targetType;

    @NotBlank(message = "What is being reported is required")
    @Size(max = 200)
    private String targetId;

    @Size(max = 500)
    private String targetTitle;

    @NotNull(message = "Please choose a reason")
    private ContentReport.Reason reason;

    @Size(max = 2000, message = "The details are too long")
    private String details;
}
