package com.housingplatform.exhibition.service;

import com.housingplatform.exhibition.dto.IngressResponse;

/**
 * Creates/deletes LiveKit Ingress endpoints so an organizer's professional camera (via OBS or a
 * hardware encoder) can publish into a room over RTMP or WHIP. Wraps the LiveKit IngressService
 * Twirp/JSON API; the API secret never leaves the server.
 */
public interface LiveKitIngressService {

    /**
     * @param type "RTMP" (default) or "WHIP"
     */
    IngressResponse createIngress(String room, String name, String type);

    void deleteIngress(String ingressId);
}
