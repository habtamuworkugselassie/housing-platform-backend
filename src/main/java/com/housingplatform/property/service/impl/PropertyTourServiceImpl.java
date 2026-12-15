package com.housingplatform.property.service.impl;

import com.housingplatform.identity.dto.AgentResponse;
import com.housingplatform.identity.service.RealEstateAgentService;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.domain.PropertyTourScene;
import com.housingplatform.property.dto.PropertyTourResponse;
import com.housingplatform.property.dto.PropertyTourSceneUpdateRequest;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.property.repository.PropertyTourSceneRepository;
import com.housingplatform.property.service.PropertyTourService;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.security.UserContext;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class PropertyTourServiceImpl implements PropertyTourService {

    static final long MAX_SCENE_BYTES = 25L * 1024 * 1024;
    static final int MAX_SCENES = 30;
    static final String NOT_PANORAMA_MESSAGE =
            "A 360° photo is twice as wide as it is high (for example 6000 × 3000).";

    /** 360-degree tour hosts whose pages may be shown in the tour's iframe (exact or subdomain). */
    static final List<String> ALLOWED_TOUR_HOSTS =
            List.of(
                    "kuula.co",
                    "my.matterport.com",
                    "matterport.com",
                    "momento360.com",
                    "cloudpano.com",
                    "app.cloudpano.com",
                    "www.theasys.io",
                    "theasys.io",
                    "panoee.com",
                    "tourmkr.com",
                    "www.youtube.com",
                    "youtube.com",
                    "youtu.be");

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final Set<String> IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");

    private final PropertyRepository propertyRepository;
    private final PropertyTourSceneRepository sceneRepository;
    private final RealEstateAgentService agentService;
    private final MediaStorageService mediaStorageService;

    @Override
    @Transactional(readOnly = true)
    public PropertyTourResponse getTour(UUID propertyId) {
        return toResponse(findProperty(propertyId));
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#propertyId"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyTourResponse addScene(UUID propertyId, MultipartFile file, String title) {
        Property property = findProperty(propertyId);
        assertCanManage(property);

        String cleanTitle = cleanTitle(title);
        if (cleanTitle == null) {
            throw new BusinessException(
                    "Give the 360° photo a title, for example \"Living room\".");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Choose a 360° photo to upload.");
        }
        if (file.getSize() > MAX_SCENE_BYTES) {
            throw new BusinessException("A 360° photo can be at most 25 MB.");
        }
        byte[] head = readHead(file);
        ImageKind kind = ImageKind.sniff(head);
        if (kind == null || !declaredAsImage(file)) {
            throw new BusinessException("A 360° photo must be a JPG, PNG or WebP image.");
        }
        int[] size = readSize(file, kind, head);
        if (size != null) {
            double ratio = (double) size[0] / size[1];
            if (ratio < 1.9 || ratio > 2.1) {
                throw new BusinessException(NOT_PANORAMA_MESSAGE);
            }
        }
        if (sceneRepository.countByPropertyId(propertyId) >= MAX_SCENES) {
            throw new BusinessException(
                    "A tour can have at most " + MAX_SCENES + " 360° photos. Delete one first.");
        }

        int nextOrder =
                sceneRepository.findByPropertyIdOrderBySortOrderAscCreatedAtAsc(propertyId).size();
        String imageUrl = mediaStorageService.save(file, "properties/" + propertyId);
        sceneRepository.save(
                PropertyTourScene.builder()
                        .property(property)
                        .title(cleanTitle)
                        .imageUrl(imageUrl)
                        .sortOrder(nextOrder)
                        .build());
        return toResponse(property);
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#propertyId"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyTourResponse updateScene(
            UUID propertyId, UUID sceneId, PropertyTourSceneUpdateRequest request) {
        Property property = findProperty(propertyId);
        assertCanManage(property);
        PropertyTourScene scene = findScene(propertyId, sceneId);
        if (request == null) {
            return toResponse(property);
        }
        if (request.getTitle() != null) {
            String cleanTitle = cleanTitle(request.getTitle());
            if (cleanTitle == null) {
                throw new BusinessException("A 360° photo needs a title.");
            }
            scene.setTitle(cleanTitle);
        }
        if (request.getInitialYaw() != null) {
            if (!Double.isFinite(request.getInitialYaw())) {
                throw new BusinessException("The starting direction must be a number.");
            }
            scene.setInitialYaw(request.getInitialYaw());
        }
        sceneRepository.save(scene);
        if (request.getSortOrder() != null) {
            moveTo(propertyId, scene, request.getSortOrder());
        }
        return toResponse(property);
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#propertyId"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyTourResponse deleteScene(UUID propertyId, UUID sceneId) {
        Property property = findProperty(propertyId);
        assertCanManage(property);
        PropertyTourScene scene = findScene(propertyId, sceneId);
        String imageUrl = scene.getImageUrl();
        sceneRepository.delete(scene);
        sceneRepository.flush();
        renumber(sceneRepository.findByPropertyIdOrderBySortOrderAscCreatedAtAsc(propertyId));
        mediaStorageService.deleteByUrl(imageUrl);
        return toResponse(property);
    }

    @Override
    @Caching(
            evict = {
                @CacheEvict(value = "properties", key = "#propertyId"),
                @CacheEvict(
                        value = {"availablePropertiesByOrg", "propertiesSearch"},
                        allEntries = true)
            })
    public PropertyTourResponse setExternalUrl(UUID propertyId, String externalUrl) {
        Property property = findProperty(propertyId);
        assertCanManage(property);
        property.setVirtualTourUrl(validateExternalUrl(externalUrl));
        propertyRepository.save(property);
        return toResponse(property);
    }

    /**
     * Null when the link is cleared; the trimmed link when it is an https link from an allowed
     * 360-degree host; otherwise refused.
     */
    static String validateExternalUrl(String externalUrl) {
        if (externalUrl == null || externalUrl.isBlank()) {
            return null;
        }
        String url = externalUrl.trim();
        String refusal =
                "Use an https link from a 360° tour service: Kuula, Matterport, Momento360,"
                        + " CloudPano, Theasys, Panoee, TourMkr or YouTube.";
        if (url.length() > 500) {
            throw new BusinessException("The tour link is too long (at most 500 characters).");
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new BusinessException(refusal);
        }
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || host == null
                || uri.getRawUserInfo() != null) {
            throw new BusinessException(refusal);
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        boolean allowed =
                ALLOWED_TOUR_HOSTS.stream()
                        .anyMatch(h -> lowerHost.equals(h) || lowerHost.endsWith("." + h));
        if (!allowed) {
            throw new BusinessException(refusal);
        }
        return url;
    }

    /**
     * The rule for the property's photos: the agent who manages the property, a super agent of the
     * property's company, or an admin. Refused with 403 rather than 400, and a caller with no agent
     * record is refused too.
     */
    private void assertCanManage(Property property) {
        if (UserContext.isAdmin()) {
            return;
        }
        AgentResponse agent;
        try {
            agent = agentService.getAgentByUserId(UserContext.getCurrentUserId());
        } catch (ResourceNotFoundException e) {
            // Signed in, but not an agent of any company.
            throw new ForbiddenOperationException(
                    "Only the property's company can change its 360° tour.");
        }
        // Same rule as editing the property: theirs, or an unassigned property of their company.
        boolean managesIt =
                agent.getId() != null
                        && PropertyServiceImpl.managesProperty(
                                property, agent.getId(), agent.getOrganizationId());
        boolean isSuperAgentOfCompany =
                Boolean.TRUE.equals(agent.getIsSuperAgent())
                        && agent.getOrganizationId() != null
                        && agent.getOrganizationId().equals(property.getRealEstateCompanyId());
        if (!managesIt && !isSuperAgentOfCompany) {
            throw new ForbiddenOperationException(
                    "Only the property's company can change its 360° tour.");
        }
    }

    private void moveTo(UUID propertyId, PropertyTourScene scene, int position) {
        List<PropertyTourScene> scenes =
                new ArrayList<>(
                        sceneRepository.findByPropertyIdOrderBySortOrderAscCreatedAtAsc(
                                propertyId));
        scenes.removeIf(s -> Objects.equals(s.getId(), scene.getId()));
        int target = Math.max(0, Math.min(position, scenes.size()));
        scenes.add(target, scene);
        renumber(scenes);
    }

    private void renumber(List<PropertyTourScene> scenes) {
        for (int i = 0; i < scenes.size(); i++) {
            if (scenes.get(i).getSortOrder() != i) {
                scenes.get(i).setSortOrder(i);
                sceneRepository.save(scenes.get(i));
            }
        }
    }

    private PropertyTourResponse toResponse(Property property) {
        List<PropertyTourResponse.Scene> scenes =
                sceneRepository
                        .findByPropertyIdOrderBySortOrderAscCreatedAtAsc(property.getId())
                        .stream()
                        .map(
                                s ->
                                        PropertyTourResponse.Scene.builder()
                                                .id(s.getId())
                                                .title(s.getTitle())
                                                .imageUrl(s.getImageUrl())
                                                .sortOrder(s.getSortOrder())
                                                .initialYaw(s.getInitialYaw())
                                                .build())
                        .toList();
        String url = property.getVirtualTourUrl();
        return PropertyTourResponse.builder()
                .externalUrl(url == null || url.isBlank() ? null : url)
                .scenes(scenes)
                .build();
    }

    private Property findProperty(UUID propertyId) {
        return propertyRepository
                .findById(propertyId)
                .orElseThrow(() -> new ResourceNotFoundException("Property", propertyId));
    }

    private PropertyTourScene findScene(UUID propertyId, UUID sceneId) {
        return sceneRepository
                .findByIdAndPropertyId(sceneId, propertyId)
                .orElseThrow(() -> new ResourceNotFoundException("PropertyTourScene", sceneId));
    }

    private static String cleanTitle(String title) {
        if (title == null || title.isBlank()) {
            return null;
        }
        String clean = title.trim();
        if (clean.length() > PropertyTourScene.TITLE_MAX_LENGTH) {
            throw new BusinessException(
                    "A 360° photo's title can be at most "
                            + PropertyTourScene.TITLE_MAX_LENGTH
                            + " characters.");
        }
        return clean;
    }

    /**
     * The type the client declared must not contradict an image: an image/* type, or a generic one
     * (some mobile uploads send application/octet-stream) with an image file name.
     */
    private static boolean declaredAsImage(MultipartFile file) {
        String type = file.getContentType();
        String base = type == null ? "" : type.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (IMAGE_TYPES.contains(base) || "image/jpg".equals(base)) {
            return true;
        }
        if (!base.isEmpty() && !"application/octet-stream".equals(base)) {
            return false;
        }
        String name = file.getOriginalFilename();
        if (name == null || name.lastIndexOf('.') < 0) {
            return false;
        }
        return IMAGE_EXTENSIONS.contains(
                name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT));
    }

    private static byte[] readHead(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(64);
        } catch (IOException e) {
            throw new BusinessException("The 360° photo could not be read. Try again.");
        }
    }

    /**
     * Width and height without decoding the whole image, or null when they cannot be read (the
     * upload is then accepted, as the owner's rule asks).
     */
    static int[] readSize(MultipartFile file, ImageKind kind, byte[] head) {
        if (kind == ImageKind.WEBP) {
            return ImageKind.webpSize(head);
        }
        try (InputStream in = file.getInputStream();
                ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                return width > 0 && height > 0 ? new int[] {width, height} : null;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            log.debug("Could not read the size of a 360° photo: {}", e.getMessage());
            return null;
        }
    }

    enum ImageKind {
        JPEG,
        PNG,
        WEBP;

        static ImageKind sniff(byte[] h) {
            if (h.length >= 3
                    && (h[0] & 0xFF) == 0xFF
                    && (h[1] & 0xFF) == 0xD8
                    && (h[2] & 0xFF) == 0xFF) {
                return JPEG;
            }
            if (h.length >= 8
                    && (h[0] & 0xFF) == 0x89
                    && h[1] == 'P'
                    && h[2] == 'N'
                    && h[3] == 'G') {
                return PNG;
            }
            if (h.length >= 12
                    && h[0] == 'R'
                    && h[1] == 'I'
                    && h[2] == 'F'
                    && h[3] == 'F'
                    && h[8] == 'W'
                    && h[9] == 'E'
                    && h[10] == 'B'
                    && h[11] == 'P') {
                return WEBP;
            }
            return null;
        }

        /** Canvas size from a WebP header (VP8, VP8L or VP8X), which ImageIO cannot read. */
        static int[] webpSize(byte[] h) {
            if (h.length < 30) {
                return null;
            }
            String chunk = new String(h, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int w;
            int hh;
            switch (chunk) {
                case "VP8X" -> {
                    w = 1 + u24(h, 24);
                    hh = 1 + u24(h, 27);
                }
                case "VP8 " -> {
                    if ((h[23] & 0xFF) != 0x9D
                            || (h[24] & 0xFF) != 0x01
                            || (h[25] & 0xFF) != 0x2A) {
                        return null;
                    }
                    w = u16(h, 26) & 0x3FFF;
                    hh = u16(h, 28) & 0x3FFF;
                }
                case "VP8L" -> {
                    if ((h[20] & 0xFF) != 0x2F) {
                        return null;
                    }
                    long bits =
                            (h[21] & 0xFFL)
                                    | (h[22] & 0xFFL) << 8
                                    | (h[23] & 0xFFL) << 16
                                    | (h[24] & 0xFFL) << 24;
                    w = (int) (bits & 0x3FFF) + 1;
                    hh = (int) ((bits >> 14) & 0x3FFF) + 1;
                }
                default -> {
                    return null;
                }
            }
            return w > 0 && hh > 0 ? new int[] {w, hh} : null;
        }

        private static int u16(byte[] h, int at) {
            return (h[at] & 0xFF) | (h[at + 1] & 0xFF) << 8;
        }

        private static int u24(byte[] h, int at) {
            return (h[at] & 0xFF) | (h[at + 1] & 0xFF) << 8 | (h[at + 2] & 0xFF) << 16;
        }
    }
}
