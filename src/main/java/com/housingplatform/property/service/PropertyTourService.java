package com.housingplatform.property.service;

import com.housingplatform.property.dto.PropertyTourResponse;
import com.housingplatform.property.dto.PropertyTourSceneUpdateRequest;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

/**
 * A property's 360-degree virtual tour. Reading it is public; changing it is for the property's
 * company (the same people who may upload its photos) and admins.
 */
public interface PropertyTourService {

    PropertyTourResponse getTour(UUID propertyId);

    PropertyTourResponse addScene(UUID propertyId, MultipartFile file, String title);

    PropertyTourResponse updateScene(
            UUID propertyId, UUID sceneId, PropertyTourSceneUpdateRequest request);

    PropertyTourResponse deleteScene(UUID propertyId, UUID sceneId);

    PropertyTourResponse setExternalUrl(UUID propertyId, String externalUrl);
}
