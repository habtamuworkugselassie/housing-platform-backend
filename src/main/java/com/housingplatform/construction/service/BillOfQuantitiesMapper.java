package com.housingplatform.construction.service;

import com.housingplatform.construction.domain.BillOfQuantities;
import com.housingplatform.construction.domain.BoQItem;
import com.housingplatform.construction.dto.BillOfQuantitiesRequest;
import com.housingplatform.construction.dto.BillOfQuantitiesResponse;
import com.housingplatform.construction.dto.BoQItemRequest;
import com.housingplatform.construction.dto.BoQItemResponse;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValuePropertyMappingStrategy;

@Mapper(
        componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface BillOfQuantitiesMapper {
    // Lines are built by the service (catalogue lookup, totals, sequence), not mapped blindly.
    @Mapping(target = "items", ignore = true)
    BillOfQuantities toEntity(BillOfQuantitiesRequest request);

    @Mapping(target = "canApprove", ignore = true)
    @Mapping(target = "summary", ignore = true)
    BillOfQuantitiesResponse toResponse(BillOfQuantities boq);

    // Cost parts are built by the service, which links each to its line.
    @Mapping(target = "components", ignore = true)
    BoQItem toItemEntity(BoQItemRequest request);

    @Mapping(target = "phaseName", ignore = true)
    BoQItemResponse toItemResponse(BoQItem item);

    default List<BoQItemResponse> mapItems(List<BoQItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        return items.stream().map(this::toItemResponse).toList();
    }
}
