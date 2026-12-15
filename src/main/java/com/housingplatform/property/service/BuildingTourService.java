package com.housingplatform.property.service;

import com.housingplatform.property.dto.PropertyTourResponse;
import com.housingplatform.property.dto.PropertyTourSceneUpdateRequest;
import java.util.UUID;
import org.springframework.web.multipart.MultipartFile;

/** A building's 360-degree virtual tour; the same shape and rules as a property's. */
public interface BuildingTourService {

    PropertyTourResponse getTour(UUID buildingId);

    PropertyTourResponse addScene(UUID buildingId, MultipartFile file, String title);

    PropertyTourResponse updateScene(
            UUID buildingId, UUID sceneId, PropertyTourSceneUpdateRequest request);

    PropertyTourResponse deleteScene(UUID buildingId, UUID sceneId);

    PropertyTourResponse setExternalUrl(UUID buildingId, String externalUrl);
}
