package com.housingplatform.identity.api;

import com.housingplatform.identity.dto.ChangePasswordRequest;
import com.housingplatform.identity.dto.PaymentPreferencesRequest;
import com.housingplatform.identity.dto.UserCreateRequest;
import com.housingplatform.identity.dto.UserResponse;
import com.housingplatform.identity.dto.UserUpdateRequest;
import com.housingplatform.identity.service.AccountSettingsService;
import com.housingplatform.identity.service.UserService;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import com.housingplatform.shared.security.annotation.AuthActionScope;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "User management APIs")
@RequiredArgsConstructor
@AuthPolicyScope(AuthPolicyScope.Policy.AUTHENTICATED)
public class UserController {

    private final UserService userService;
    private final AccountSettingsService accountSettingsService;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @Operation(
            summary = "List users",
            description = "Retrieve all users with pagination and filtering (admin only)")
    public ResponseEntity<org.springframework.data.domain.Page<UserResponse>> getAllUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "20") Integer size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam java.util.Map<String, String> params) {
        // Parse sort parameter (format: "field,direction" or "field")
        Sort sortObj = Sort.unsorted();
        if (sort != null && !sort.trim().isEmpty()) {
            String[] sortParts = sort.split(",");
            if (sortParts.length == 2) {
                Sort.Direction direction =
                        sortParts[1].trim().equalsIgnoreCase("asc")
                                ? Sort.Direction.ASC
                                : Sort.Direction.DESC;
                sortObj = Sort.by(direction, sortParts[0].trim());
            } else if (sortParts.length == 1) {
                sortObj = Sort.by(Sort.Direction.DESC, sortParts[0].trim());
            }
        }
        org.springframework.data.domain.Pageable pageable =
                org.springframework.data.domain.PageRequest.of(page, size, sortObj);
        org.springframework.data.domain.Page<UserResponse> users =
                userService.getAllUsers(
                        search != null ? search : params.get("q"), role, status, pageable, params);
        return ResponseEntity.ok(users);
    }

    @PostMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @AuthActionScope("users.create")
    @Operation(
            summary = "Create user",
            description =
                    "Create a new user with specified roles (admin only). Any role including ADMIN is allowed.")
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody UserCreateRequest request) {
        UserResponse created = userService.createUser(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get user by ID",
            description = "Your own account, or any account for admins. Others get 404.")
    public ResponseEntity<UserResponse> getUserById(@PathVariable UUID id) {
        // The response carries email, phone and roles: never hand it to other signed-in users.
        if (!id.equals(UserContext.getCurrentUserIdOrNull())
                && !UserContext.isAdmin()
                && !UserContext.isSuperAdmin()) {
            throw new ResourceNotFoundException("User", id);
        }
        UserResponse user = userService.getUserById(id);
        return ResponseEntity.ok(user);
    }

    @GetMapping("/me")
    @Operation(
            summary = "Get current user",
            description = "Retrieve current authenticated user information")
    public ResponseEntity<UserResponse> getCurrentUser() {
        UserResponse user = userService.getCurrentUserFromContext();
        return ResponseEntity.ok(user);
    }

    @PutMapping("/me")
    @Operation(
            summary = "Update current user",
            description = "Update current authenticated user information")
    public ResponseEntity<UserResponse> updateCurrentUser(
            @Valid @RequestBody UserUpdateRequest userRequest) {
        UUID userId = UserContext.getCurrentUserId();
        UserResponse updated = userService.updateUser(userId, userRequest);
        return ResponseEntity.ok(updated);
    }

    @PostMapping("/me/password")
    @Operation(
            summary = "Set or change my password",
            description =
                    "Sets a first password on a passwordless account, or changes the current one (which must"
                            + " then be given). Lets buyers who signed up while ordering sign in with a password.")
    public ResponseEntity<UserResponse> changeMyPassword(
            @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok(
                accountSettingsService.changePassword(UserContext.getCurrentUserId(), request));
    }

    @PutMapping("/me/payment-preferences")
    @Operation(
            summary = "Update my payment preferences",
            description =
                    "The payment method preselected at checkout and the mobile-money number passed to Chapa.")
    public ResponseEntity<UserResponse> updateMyPaymentPreferences(
            @Valid @RequestBody PaymentPreferencesRequest request) {
        return ResponseEntity.ok(
                accountSettingsService.updatePaymentPreferences(
                        UserContext.getCurrentUserId(), request));
    }

    @PostMapping(value = "/me/profile-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Upload profile image",
            description = "Uploads a new profile image for the current authenticated user")
    public ResponseEntity<UserResponse> uploadProfileImage(
            @RequestParam("file") MultipartFile file) {
        UUID userId = UserContext.getCurrentUserId();
        UserResponse updated = userService.uploadProfileImage(userId, file);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/me")
    @Operation(
            summary = "Delete my account",
            description =
                    "Permanently closes the signed-in user's account and scrubs their personal data. Irreversible.")
    public ResponseEntity<Void> deleteCurrentUser() {
        userService.deleteOwnAccount();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/profile-image/{attachmentId}/file")
    @AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
    @Operation(
            summary = "Get user profile image",
            description = "Retrieve profile image for a user. Public access.")
    public ResponseEntity<byte[]> getUserProfileImage(
            @PathVariable UUID id, @PathVariable UUID attachmentId) {
        return userService.getUserProfileImage(id, attachmentId);
    }

    @PutMapping("/{id}")
    @AuthPolicyScope(AuthPolicyScope.Policy.ADMIN_SECURED)
    @AuthActionScope("users.update")
    @Operation(summary = "Update user", description = "Update user information (admin only)")
    public ResponseEntity<UserResponse> updateUser(
            @PathVariable UUID id, @Valid @RequestBody UserUpdateRequest userRequest) {
        UserResponse updated = userService.updateUser(id, userRequest);
        return ResponseEntity.ok(updated);
    }
}
