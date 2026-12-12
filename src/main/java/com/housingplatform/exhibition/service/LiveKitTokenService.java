package com.housingplatform.exhibition.service;

/**
 * Mints LiveKit access tokens. A LiveKit token is a standard JWT signed HS256 with the LiveKit API
 * secret, carrying a {@code video} grant claim that determines what the holder may do. This is the
 * gate: a broadcaster only ever receives a token with {@code canPublish=true} after an organizer
 * has approved their go-live request.
 */
public interface LiveKitTokenService {

    /**
     * @param identity stable participant identity (unique within the room)
     * @param name display name
     * @param room room name
     * @param canPublish may send audio/video (broadcaster) vs subscribe-only (viewer)
     * @param roomAdmin server-side moderation rights (used for the kill-switch admin token)
     * @param ttlSeconds token lifetime
     */
    String mint(
            String identity,
            String name,
            String room,
            boolean canPublish,
            boolean roomAdmin,
            long ttlSeconds);

    /** Server-API token for the RoomService / IngressService Twirp calls (kill-switch, ingress). */
    String mintServerAdmin(String room, boolean roomAdmin, boolean ingressAdmin, long ttlSeconds);

    /**
     * Server-API token for the EgressService Twirp calls (start/stop RTMP simulcast, recording).
     */
    String mintEgressAdmin(long ttlSeconds);
}
