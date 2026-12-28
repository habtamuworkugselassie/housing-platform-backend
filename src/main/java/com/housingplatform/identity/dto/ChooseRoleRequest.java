package com.housingplatform.identity.dto;

import com.housingplatform.identity.domain.User;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.Data;

/**
 * A freshly signed-up user (e.g. after Google/Apple sign-in) choosing their workspace role. Only
 * non-privileged roles are accepted, and only while the account has not yet settled into a
 * workspace. For a company role the user may link an existing approved organization of the matching
 * type ({@link #organizationId}); leaving it blank keeps the role so the user can register a new
 * company next.
 */
@Data
public class ChooseRoleRequest {

    @NotNull(message = "Role is required")
    private User.UserRole role;

    /**
     * Optional. For REALTOR, BANKER, or SUPPLIER, link to an existing <strong>approved</strong>
     * organization of the matching type to join it; omit it to register a new company afterwards.
     */
    private UUID organizationId;
}
