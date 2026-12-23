package com.housingplatform.media.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.StandardMultipartHttpServletRequest;

/**
 * The app sent every file as {@code application/octet-stream} and each upload that wants a picture
 * refused it. A file with no kind of its own is taken by its name; one that names its kind is left.
 */
class UploadTypeFilterTest {

    private static MultipartFile received(String filename, String declared) throws Exception {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/v1/users/me/profile-image");
        request.setContentType("multipart/form-data; boundary=x");
        MockPart part = new MockPart("file", filename, new byte[] {1, 2, 3});
        if (declared != null) part.getHeaders().set("Content-Type", declared);
        request.addPart(part);
        request.addPart(new MockPart("title", "A field, not a file".getBytes()));

        AtomicReference<HttpServletRequest> passedOn = new AtomicReference<>();
        new UploadTypeFilter()
                .doFilter(
                        request,
                        new MockHttpServletResponse(),
                        (req, res) -> passedOn.set((HttpServletRequest) req));

        // As a controller receives it.
        StandardMultipartHttpServletRequest multipart =
                new StandardMultipartHttpServletRequest(passedOn.get());
        // A field that is not a file is passed on as it came.
        assertThat(passedOn.get().getPart("title").getClass()).isEqualTo(MockPart.class);
        return multipart.getFile("file");
    }

    @Test
    void aFileSentWithNoKindIsTakenByItsName() throws Exception {
        assertThat(received("IMG_2041.JPG", "application/octet-stream").getContentType())
                .isEqualTo("image/jpeg");
        assertThat(received("logo.png", null).getContentType()).isEqualTo("image/png");
        assertThat(received("walk.mp4", "application/octet-stream").getContentType())
                .isEqualTo("video/mp4");
        assertThat(received("licence.pdf", "application/octet-stream").getContentType())
                .isEqualTo("application/pdf");
        assertThat(received("IMG_2041.JPG", "application/octet-stream").getOriginalFilename())
                .isEqualTo("IMG_2041.JPG");
    }

    @Test
    void aFileThatNamesItsKindIsLeftAsItIs() throws Exception {
        assertThat(received("photo.jpg", "image/webp").getContentType()).isEqualTo("image/webp");
        // A script named like a picture is still a script when it says so.
        assertThat(received("photo.jpg", "text/html").getContentType()).isEqualTo("text/html");
    }

    @Test
    void aNameThatSaysNothingChangesNothing() throws Exception {
        assertThat(received("receipt", "application/octet-stream").getContentType())
                .isEqualTo("application/octet-stream");
    }

    @Test
    void aRequestThatIsNotAnUploadIsNotTouched() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/enquiries");
        request.setContentType("application/json");
        AtomicReference<Object> passedOn = new AtomicReference<>();
        new UploadTypeFilter()
                .doFilter(request, new MockHttpServletResponse(), (req, res) -> passedOn.set(req));
        assertThat(passedOn.get()).isSameAs(request);
    }
}
