package com.housingplatform.exhibition.service;

/**
 * Thin client for LiveKit's server RoomService (Twirp/JSON), used for the kill-switch. Best-effort:
 * the DB status is authoritative; this forcibly disconnects an in-flight stream.
 */
public interface LiveKitRoomService {

    /**
     * Ensure a LiveKit room exists. Rooms are created lazily when the first participant joins, but
     * egress (recording / composite simulcast) must attach to an existing room — starting egress
     * before the broadcaster has connected fails with "requested room does not exist". Pre-creating
     * the room here (idempotent) lets egress attach immediately; it captures the feed as soon as
     * the broadcaster publishes. empty_timeout closes the room if nobody ever connects.
     * Best-effort.
     */
    void createRoom(String room);

    /** Force-close a room: disconnects the broadcaster and all viewers immediately. */
    void deleteRoom(String room);
}
