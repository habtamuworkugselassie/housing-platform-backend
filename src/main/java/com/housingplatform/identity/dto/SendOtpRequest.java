package com.housingplatform.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request to send an OTP to a phone number")
public class SendOtpRequest {

    @NotBlank(message = "Phone number or email is required")
    @Schema(
            description = "The account's phone number (any common form) or its email address",
            example = "+251911234567")
    private String phoneNumber;

    @Schema(
            description = "Language for the emailed code: \"am\" for Amharic, otherwise English",
            example = "en")
    private String lang;
}
