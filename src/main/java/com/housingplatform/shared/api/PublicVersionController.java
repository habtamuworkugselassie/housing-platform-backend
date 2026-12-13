package com.housingplatform.shared.api;

import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Says which release is running. The values are baked into the image by the deploy workflow
 * (APP_VERSION, APP_COMMIT, APP_BUILT_AT); a build made any other way reports "dev".
 */
@RestController
@RequestMapping("/api/v1/public/version")
@Tag(name = "Version", description = "Which release is deployed")
@AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
public class PublicVersionController {

    private final Map<String, String> info = new LinkedHashMap<>();

    public PublicVersionController(
            @Value("${APP_VERSION:dev}") String version,
            @Value("${APP_COMMIT:}") String commit,
            @Value("${APP_BUILT_AT:}") String builtAt) {
        info.put("version", version.isBlank() ? "dev" : version.trim());
        info.put(
                "commit",
                commit == null || commit.isBlank() || commit.equals("unknown")
                        ? ""
                        : commit.trim());
        info.put("builtAt", builtAt == null ? "" : builtAt.trim());
    }

    @GetMapping
    @Operation(summary = "Version, commit and build time of the running backend")
    public Map<String, String> version() {
        return info;
    }
}
