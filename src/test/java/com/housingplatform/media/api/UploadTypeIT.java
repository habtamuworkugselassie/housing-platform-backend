package com.housingplatform.media.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.exhibition.domain.ExhibitionVideoFeedback;
import com.housingplatform.exhibition.repository.ExhibitionVideoFeedbackRepository;
import com.housingplatform.media.service.MediaStorageService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Through the real web server, as the app sends it: a file marked {@code application/octet-stream}
 * is taken by its name, so an upload that wants a video accepts a video and still refuses the rest.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UploadTypeIT extends BaseIntegrationTest {

    private static final String EMAIL = "upload-type-it@example.test";

    @LocalServerPort int port;
    @Autowired ExhibitionVideoFeedbackRepository feedback;
    @Autowired MediaStorageService storage;

    @AfterEach
    void removeWhatWasStored() {
        List<ExhibitionVideoFeedback> mine =
                feedback.findAll().stream()
                        .filter(f -> EMAIL.equals(f.getSubmitterEmail()))
                        .toList();
        mine.forEach(f -> storage.deleteByUrl(f.getVideoUrl()));
        feedback.deleteAll(mine);
    }

    /**
     * Posts a testimonial whose file is sent with no kind of its own, as the app sent every file.
     */
    private HttpResponse<String> send(String filename) throws Exception {
        String boundary = "----uploadTypeIT";
        String body =
                field(boundary, "name", "Upload type test")
                        + field(boundary, "email", EMAIL)
                        + "--"
                        + boundary
                        + "\r\n"
                        + "Content-Disposition: form-data; name=\"file\"; filename=\""
                        + filename
                        + "\"\r\n"
                        + "Content-Type: application/octet-stream\r\n\r\n"
                        + "not really a video\r\n"
                        + "--"
                        + boundary
                        + "--\r\n";
        HttpRequest request =
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://localhost:"
                                                + port
                                                + "/api/v1/exhibition/video-feedback"))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                        .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String field(String boundary, String name, String value) {
        return "--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\""
                + name
                + "\"\r\n\r\n"
                + value
                + "\r\n";
    }

    @Test
    void aVideoSentWithNoKindIsAcceptedByItsName() throws Exception {
        HttpResponse<String> response = send("clip.mp4");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    @Test
    void aFileThatIsNotAVideoIsStillRefused() throws Exception {
        HttpResponse<String> response = send("notes.pdf");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("The uploaded file must be a video.");
    }
}
