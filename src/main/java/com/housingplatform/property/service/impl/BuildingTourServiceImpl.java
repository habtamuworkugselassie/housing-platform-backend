package com.housingplatform.property.service.impl;

import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Building;
import com.housingplatform.property.domain.PropertyTourScene;
import com.housingplatform.property.dto.PropertyTourResponse;
import com.housingplatform.property.dto.PropertyTourSceneUpdateRequest;
import com.housingplatform.property.repository.BuildingRepository;
import com.housingplatform.property.repository.PropertyTourSceneRepository;
import com.housingplatform.property.service.BuildingService;
import com.housingplatform.property.service.BuildingTourService;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * A building's 360° tour: the same scenes, checks and link rules as a property's tour
 * (PropertyTourServiceImpl), kept on the building. Changing it is for the building's company or an
 * admin, as for its photos.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class BuildingTourServiceImpl implements BuildingTourService {

    private final BuildingRepository buildingRepository;
    private final PropertyTourSceneRepository sceneRepository;
    private final BuildingService buildingService;
    private final MediaStorageService mediaStorageService;

    @Override
    @Transactional(readOnly = true)
    public PropertyTourResponse getTour(UUID buildingId) {
        return toResponse(findBuilding(buildingId));
    }

    @Override
    public PropertyTourResponse addScene(UUID buildingId, MultipartFile file, String title) {
        Building building = findBuilding(buildingId);
        buildingService.checkCanChange(buildingId);
        String cleanTitle = PropertyTourServiceImpl.checkNewScene(file, title);
        PropertyTourServiceImpl.checkRoomForScene(sceneRepository.countByBuildingId(buildingId));
        int nextOrder =
                sceneRepository.findByBuildingIdOrderBySortOrderAscCreatedAtAsc(buildingId).size();
        String imageUrl = mediaStorageService.save(file, "buildings/" + buildingId);
        sceneRepository.save(
                PropertyTourScene.builder()
                        .building(building)
                        .title(cleanTitle)
                        .imageUrl(imageUrl)
                        .sortOrder(nextOrder)
                        .build());
        return toResponse(building);
    }

    @Override
    public PropertyTourResponse updateScene(
            UUID buildingId, UUID sceneId, PropertyTourSceneUpdateRequest request) {
        Building building = findBuilding(buildingId);
        buildingService.checkCanChange(buildingId);
        PropertyTourServiceImpl.applySceneUpdate(
                findScene(buildingId, sceneId),
                request,
                sceneRepository.findByBuildingIdOrderBySortOrderAscCreatedAtAsc(buildingId),
                sceneRepository::save);
        return toResponse(building);
    }

    @Override
    public PropertyTourResponse deleteScene(UUID buildingId, UUID sceneId) {
        Building building = findBuilding(buildingId);
        buildingService.checkCanChange(buildingId);
        PropertyTourScene scene = findScene(buildingId, sceneId);
        String imageUrl = scene.getImageUrl();
        sceneRepository.delete(scene);
        sceneRepository.flush();
        PropertyTourServiceImpl.renumber(
                sceneRepository.findByBuildingIdOrderBySortOrderAscCreatedAtAsc(buildingId),
                sceneRepository::save);
        mediaStorageService.deleteByUrl(imageUrl);
        return toResponse(building);
    }

    @Override
    public PropertyTourResponse setExternalUrl(UUID buildingId, String externalUrl) {
        Building building = findBuilding(buildingId);
        buildingService.checkCanChange(buildingId);
        building.setVirtualTourUrl(PropertyTourServiceImpl.validateExternalUrl(externalUrl));
        buildingRepository.save(building);
        return toResponse(building);
    }

    private PropertyTourResponse toResponse(Building building) {
        return PropertyTourServiceImpl.tourOf(
                building.getVirtualTourUrl(),
                sceneRepository.findByBuildingIdOrderBySortOrderAscCreatedAtAsc(building.getId()));
    }

    private Building findBuilding(UUID buildingId) {
        return buildingRepository
                .findById(buildingId)
                .orElseThrow(() -> new ResourceNotFoundException("Building", buildingId));
    }

    private PropertyTourScene findScene(UUID buildingId, UUID sceneId) {
        return sceneRepository
                .findByIdAndBuildingId(sceneId, buildingId)
                .orElseThrow(() -> new ResourceNotFoundException("PropertyTourScene", sceneId));
    }
}
