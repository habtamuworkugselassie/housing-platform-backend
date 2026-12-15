package com.housingplatform.property.service;

import com.housingplatform.property.dto.BuildingRequest;
import com.housingplatform.property.dto.BuildingResponse;
import java.util.List;
import java.util.UUID;

public interface BuildingService {
    BuildingResponse createBuilding(UUID companyId, BuildingRequest request);

    BuildingResponse getBuildingById(UUID id);

    List<BuildingResponse> getBuildingsByCompanyId(UUID companyId);

    List<BuildingResponse> getBuildingsByAgentId(UUID agentId);

    BuildingResponse updateBuilding(UUID companyId, UUID buildingId, BuildingRequest request);

    /** Adds pictures or videos to a building (its own, not its units'). */
    BuildingResponse uploadBuildingMedia(
            UUID buildingId,
            java.util.List<org.springframework.web.multipart.MultipartFile> files,
            java.util.List<String> captions);

    /** Removes one picture or video of a building. */
    BuildingResponse deleteBuildingImage(UUID buildingId, UUID imageId);

    /**
     * Refuses unless the caller may change this building: an admin, or the building's company (its
     * own account or one of its agents).
     */
    void checkCanChange(UUID buildingId);

    /** Deletes a building and its properties. */
    void deleteBuilding(UUID companyId, UUID buildingId);

    List<BuildingResponse> getAllBuildings(String city, String buildingType);

    List<BuildingResponse> searchBuildings(
            String companyName,
            String city,
            String state,
            String country,
            String name,
            Integer limit);
}
