package com.housingplatform.exhibition.service;

import com.housingplatform.exhibition.dto.EgressRecording;
import java.util.List;

/**
 * Starts/stops a LiveKit <b>RoomComposite egress</b> that re-streams a live room out to one or more
 * external RTMP(S) destinations (YouTube Live, Facebook Live, TikTok, …) in real time — the
 * "simulcast" feature. Wraps the LiveKit EgressService Twirp/JSON API; RTMP stream keys never leave
 * the server (they are pushed straight to LiveKit and never returned to any client).
 */
public interface LiveKitEgressService {

    /**
     * Start a composite egress of {@code room} pushing to every RTMP URL in {@code rtmpUrls}.
     *
     * @return the egress id (store it so the stream can be stopped later)
     */
    String startRtmp(String room, List<String> rtmpUrls);

    /**
     * Start a RoomComposite <b>file</b> egress that records {@code room} to a single MP4 written
     * into the egress container's {@code livekit.recordingDir}. Returns the relative filename (used
     * to build the public URL) plus the egress id, or {@code null} if recording is
     * disabled/unconfigured.
     *
     * @return a {@link Recording} handle, or {@code null} when recording is off
     */
    EgressRecording startFileRecording(String room);

    /**
     * Start a <b>TrackComposite</b> file egress: muxes one audio + one video track into a single
     * MP4 with <i>no</i> headless-Chromium web compositor, so it runs on a modest (1 vCPU) host
     * where the RoomComposite recorder cannot. It records only the given tracks (the broadcaster) —
     * co-hosts are not composited in. Keep the published video codec H.264 so this is a remux, not
     * a transcode.
     *
     * @return a {@link Recording} handle, or {@code null} when recording is off / no tracks given
     */
    EgressRecording startTrackComposite(String room, String audioTrackId, String videoTrackId);

    /** Stop a running egress. Best-effort: never throws (used on cleanup / kill-switch paths). */
    void stop(String egressId);
}
