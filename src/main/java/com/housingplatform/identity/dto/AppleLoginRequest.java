package com.housingplatform.identity.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "Sign in or register with Apple, from the iPhone app")
public class AppleLoginRequest {

    @NotBlank(message = "Apple credential is required")
    @Schema(description = "The identity token Apple returned to the app")
    private String identityToken;

    @Schema(
            description =
                    "The one-time authorization code Apple returned with it; lets the server tell Apple"
                            + " when the account is deleted")
    private String authorizationCode;

    @Size(max = 100)
    @Schema(description = "Given name. Apple shares the name only the first time a person signs in")
    private String givenName;

    @Size(max = 100)
    private String familyName;
}
