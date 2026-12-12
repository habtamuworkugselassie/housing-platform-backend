package com.housingplatform.exhibition.service;

import com.housingplatform.exhibition.dto.SimulcastTargetRequest;
import com.housingplatform.exhibition.dto.SimulcastTargetResponse;
import java.util.List;
import java.util.UUID;

/** Admin CRUD for reusable social RTMP destinations (simulcast targets). */
public interface SimulcastTargetService {

    List<SimulcastTargetResponse> list();

    SimulcastTargetResponse create(SimulcastTargetRequest req);

    SimulcastTargetResponse update(UUID id, SimulcastTargetRequest req);

    void delete(UUID id);
}
