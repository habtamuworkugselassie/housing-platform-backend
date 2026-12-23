package com.housingplatform.media.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * An uploaded file that does not say what kind of file it is gets its kind from its name.
 *
 * <p>The app sent every file as {@code application/octet-stream}, and each upload that wants a
 * picture, a video or a document refused it ("Profile image must be a JPG, PNG, GIF or WebP image",
 * "must be an image or video"). The checks stay where they are; here, once for every upload, a file
 * with no kind of its own is given the one its name's ending stands for (Spring's own table, {@link
 * MediaTypeFactory}). A file that names its kind is left as it is.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class UploadTypeFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String type = request.getContentType();
        return type == null || !type.toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(new NamedUploads(request), response);
    }

    /** The kind a file is taken to be: its own when it names one, else its name's. */
    static String kindOf(String declared, String filename) {
        String base =
                declared == null ? "" : declared.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (!base.isEmpty() && !MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(base)) {
            return declared;
        }
        if (filename == null || filename.isBlank()) return declared;
        return MediaTypeFactory.getMediaType(filename).map(MediaType::toString).orElse(declared);
    }

    private static final class NamedUploads extends HttpServletRequestWrapper {

        NamedUploads(HttpServletRequest request) {
            super(request);
        }

        @Override
        public Collection<Part> getParts() throws IOException, ServletException {
            List<Part> parts = new ArrayList<>();
            for (Part part : super.getParts()) {
                parts.add(named(part));
            }
            return parts;
        }

        @Override
        public Part getPart(String name) throws IOException, ServletException {
            return named(super.getPart(name));
        }

        private static Part named(Part part) {
            if (part == null || part.getSubmittedFileName() == null) return part;
            String kind = kindOf(part.getContentType(), part.getSubmittedFileName());
            return kind == null || kind.equals(part.getContentType())
                    ? part
                    : new NamedPart(part, kind);
        }
    }

    /** A file as it arrived, saying the kind its name stands for. */
    private record NamedPart(Part part, String kind) implements Part {

        @Override
        public String getContentType() {
            return kind;
        }

        @Override
        public String getHeader(String name) {
            return "content-type".equalsIgnoreCase(name) ? kind : part.getHeader(name);
        }

        @Override
        public Collection<String> getHeaders(String name) {
            return "content-type".equalsIgnoreCase(name) ? List.of(kind) : part.getHeaders(name);
        }

        @Override
        public Collection<String> getHeaderNames() {
            return part.getHeaderNames();
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return part.getInputStream();
        }

        @Override
        public String getName() {
            return part.getName();
        }

        @Override
        public String getSubmittedFileName() {
            return part.getSubmittedFileName();
        }

        @Override
        public long getSize() {
            return part.getSize();
        }

        @Override
        public void write(String fileName) throws IOException {
            part.write(fileName);
        }

        @Override
        public void delete() throws IOException {
            part.delete();
        }
    }
}
