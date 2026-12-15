package com.housingplatform.property.api;

import com.housingplatform.property.dto.PropertyTourLinkRequest;
import com.housingplatform.property.dto.PropertyTourResponse;
import com.housingplatform.property.dto.PropertyTourSceneUpdateRequest;
import com.housingplatform.property.service.PropertyTourService;
import com.housingplatform.shared.security.annotation.AuthActionScope;
import com.housingplatform.shared.security.annotation.AuthPolicyScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * A property's 360-degree virtual tour. Reading it is public, like the property page. Changing it
 * follows the rule for the property's photos: the property's company (its agent or a super agent)
 * or an admin. Every change answers with the whole tour.
 */
@RestController
@RequestMapping("/api/v1/properties/{id}/tour")
@Tag(name = "Property virtual tour", description = "360-degree tours of a property")
@RequiredArgsConstructor
public class PropertyTourController {

    private final PropertyTourService tourService;

    @GetMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.UNSECURED)
    @Operation(
            summary = "Get a property's 360° tour",
            description = "Public. The external tour link and the 360° scenes, in order.")
    public ResponseEntity<PropertyTourResponse> getTour(@PathVariable UUID id) {
        return ResponseEntity.ok(tourService.getTour(id));
    }

    @PostMapping(value = "/scenes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @AuthActionScope("properties.update")
    @Operation(
            summary = "Add a 360° scene",
            description =
                    "Upload one equirectangular 360° photo (JPG, PNG or WebP, 2:1, up to 25 MB) with a"
                            + " title. At most 30 per property.")
    public ResponseEntity<PropertyTourResponse> addScene(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file,
            @RequestParam("title") String title) {
        return ResponseEntity.ok(tourService.addScene(id, file, title));
    }

    @PatchMapping("/scenes/{sceneId}")
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @AuthActionScope("properties.update")
    @Operation(
            summary = "Rename, move or aim a 360° scene",
            description =
                    "Fields left out are unchanged. sortOrder is the scene's new position from 0; the"
                            + " other scenes move to make room.")
    public ResponseEntity<PropertyTourResponse> updateScene(
            @PathVariable UUID id,
            @PathVariable UUID sceneId,
            @RequestBody PropertyTourSceneUpdateRequest request) {
        return ResponseEntity.ok(tourService.updateScene(id, sceneId, request));
    }

    @DeleteMapping("/scenes/{sceneId}")
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @AuthActionScope("properties.update")
    @Operation(summary = "Delete a 360° scene", description = "Also deletes the stored photo.")
    public ResponseEntity<PropertyTourResponse> deleteScene(
            @PathVariable UUID id, @PathVariable UUID sceneId) {
        return ResponseEntity.ok(tourService.deleteScene(id, sceneId));
    }

    @PutMapping
    @AuthPolicyScope(AuthPolicyScope.Policy.REALTOR_SECURED)
    @AuthActionScope("properties.update")
    @Operation(
            summary = "Set or clear the external tour link",
            description =
                    "An https link from a known 360° host (Kuula, Matterport, Momento360, CloudPano,"
                            + " Theasys, Panoee, TourMkr, YouTube). Null or blank clears it.")
    public ResponseEntity<PropertyTourResponse> setExternalUrl(
            @PathVariable UUID id, @RequestBody PropertyTourLinkRequest request) {
        return ResponseEntity.ok(
                tourService.setExternalUrl(id, request == null ? null : request.getExternalUrl()));
    }
}
