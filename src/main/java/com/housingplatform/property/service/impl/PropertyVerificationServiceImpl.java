package com.housingplatform.property.service.impl;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.domain.PropertyDocument;
import com.housingplatform.property.domain.PropertyDocument.DocumentStatus;
import com.housingplatform.property.domain.PropertyDocument.DocumentType;
import com.housingplatform.property.domain.PropertyVerification;
import com.housingplatform.property.domain.PropertyVerification.Status;
import com.housingplatform.property.domain.PropertyVerificationAuditLog;
import com.housingplatform.property.domain.PropertyVerificationDocument;
import com.housingplatform.property.dto.PropertyIdentityChanged;
import com.housingplatform.property.dto.PropertyVerificationRequest;
import com.housingplatform.property.dto.PropertyVerificationResponse;
import com.housingplatform.property.dto.PropertyVerificationResponse.AuditEntry;
import com.housingplatform.property.dto.PropertyVerificationResponse.CaseDocument;
import com.housingplatform.property.dto.PropertyVerificationResponse.DocumentKind;
import com.housingplatform.property.dto.PropertyVerificationResponse.SameParcel;
import com.housingplatform.property.dto.VerificationDecisionRequest;
import com.housingplatform.property.repository.PropertyDocumentRepository;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.property.repository.PropertyVerificationAuditLogRepository;
import com.housingplatform.property.repository.PropertyVerificationDocumentRepository;
import com.housingplatform.property.repository.PropertyVerificationRepository;
import com.housingplatform.property.service.PropertyDocumentService;
import com.housingplatform.property.service.PropertyVerificationProvider;
import com.housingplatform.property.service.PropertyVerificationProvider.CheckResult;
import com.housingplatform.property.service.PropertyVerificationService;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.exception.ResourceNotFoundException;
import com.housingplatform.shared.repository.TableQuery;
import com.housingplatform.shared.security.UserContext;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class PropertyVerificationServiceImpl implements PropertyVerificationService {

    private static final String ADMIN_PAGE = "/admin/property-verifications";

    /** A case in one of these states still claims its parcel. */
    private static final Set<Status> CLAIMING =
            EnumSet.of(Status.PENDING, Status.IN_REVIEW, Status.NEEDS_INFO, Status.VERIFIED);

    private final PropertyVerificationRepository verifications;
    private final PropertyVerificationDocumentRepository caseDocuments;
    private final PropertyVerificationAuditLogRepository auditLogs;
    private final PropertyDocumentRepository documents;
    private final PropertyDocumentService documentService;
    private final PropertyRepository properties;
    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final NotificationRepository notifications;
    private final MediaStorageService storage;
    private final ApplicationEventPublisher events;
    private final List<PropertyVerificationProvider> providers;

    /** How long a verification holds when the reviewer names no other time. */
    @Value("${app.property-verification.valid-months:12}")
    private int validMonths = 12;

    @Value("${app.property-verification.max-valid-months:24}")
    private int maxValidMonths = 24;

    // ------------------------------------------------------------------ the seller

    @Override
    @Transactional(readOnly = true)
    public PropertyVerificationResponse current(UUID propertyId) {
        Property property = documentService.requireManaged(propertyId);
        PropertyVerification v =
                verifications
                        .findFirstByPropertyIdOrderByCreatedAtDesc(property.getId())
                        .orElse(null);
        if (v == null) {
            v = PropertyVerification.builder().property(property).build();
            v.setUnitNumber(property.getUnitNumber());
        }
        return toResponse(v, UserContext.isAdmin());
    }

    @Override
    public PropertyVerificationResponse save(UUID propertyId, PropertyVerificationRequest request) {
        Property property = documentService.requireManaged(propertyId);
        PropertyVerification v =
                verifications
                        .findFirstByPropertyIdOrderByCreatedAtDesc(property.getId())
                        .orElse(null);
        if (v != null && v.getStatus().inQueue()) {
            throw new BusinessException(
                    "The verification is being reviewed and cannot be changed now.");
        }
        boolean fresh = v == null || !v.getStatus().editable();
        if (fresh) {
            // The last case is closed (verified, rejected, expired, revoked): a new one starts and
            // the old one stays as it was, with its history.
            v = PropertyVerification.builder().property(property).status(Status.DRAFT).build();
        }
        v.setSubCity(clean(request.subCity()));
        v.setWoreda(clean(request.woreda()));
        v.setHouseNumber(clean(request.houseNumber()));
        v.setParcelUpic(clean(request.parcelUpic()));
        v.setParcelKey(key(request.parcelUpic()));
        v.setUnitNumber(clean(request.unitNumber()));
        v.setTitleDeedRef(clean(request.titleDeedRef()));
        v.setOwnerName(clean(request.ownerName()));
        v.setOwnerFaydaNumber(clean(request.ownerFaydaNumber()));
        v.setListedByRepresentative(Boolean.TRUE.equals(request.listedByRepresentative()));
        v.setJurisdictionCode(jurisdiction(property.getCity(), v.getSubCity()));
        PropertyVerification saved = verifications.save(v);
        if (fresh) {
            audit(saved, null, Status.DRAFT, "Started by the seller.", null);
        }
        return toResponse(saved, UserContext.isAdmin());
    }

    @Override
    public PropertyVerificationResponse submit(UUID propertyId) {
        Property property = documentService.requireManaged(propertyId);
        PropertyVerification v =
                verifications
                        .findFirstByPropertyIdOrderByCreatedAtDesc(property.getId())
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                "Write the parcel and the owner first, then send it for verification."));
        if (!v.getStatus().editable()) {
            // Sent twice (a double press, a retry): the case stands as it is.
            if (v.getStatus().inQueue()) return toResponse(v, UserContext.isAdmin());
            throw new BusinessException(
                    "This verification is closed. Change the details to start a new one.");
        }
        List<PropertyDocument> docs =
                documents.findByPropertyIdOrderByCreatedAtAsc(property.getId()).stream()
                        .filter(d -> d.getStatus() != DocumentStatus.REJECTED)
                        .toList();
        List<String> missing = missing(v, docs);
        if (!missing.isEmpty()) {
            throw new BusinessException(String.join(" ", missing));
        }

        // The documents as they are now, each with its fingerprint: a file changed later shows.
        caseDocuments.deleteByVerificationId(v.getId());
        caseDocuments.flush();
        for (PropertyDocument d : docs) {
            caseDocuments.save(
                    PropertyVerificationDocument.builder()
                            .verification(v)
                            .document(d)
                            .docType(d.getDocumentType())
                            .sha256Hash(d.getSha256())
                            .build());
        }

        Status from = v.getStatus();
        List<PropertyVerification> same = sameParcel(v);
        v.setDuplicateParcel(!same.isEmpty());
        v.setStatus(Status.PENDING);
        v.setSubmittedAt(LocalDateTime.now());
        v.setSubmittedByUserId(UserContext.getCurrentUserIdOrNull());
        v.setInfoRequest(null);
        CheckResult check = askProvider(v);
        PropertyVerification saved = verifications.save(v);
        audit(
                saved,
                from,
                Status.PENDING,
                "Sent for verification with "
                        + docs.size()
                        + " documents."
                        + (same.isEmpty() ? "" : " The same parcel is stated on another listing.")
                        + (check.detail() != null ? " " + check.detail() : ""),
                check.payloadRef());

        // A verified listing whose parcel or owner is now stated differently is no longer what was
        // verified: the old verification is withdrawn while the new case is reviewed.
        verifications
                .findFirstByPropertyIdAndStatusOrderByCreatedAtDesc(
                        property.getId(), Status.VERIFIED)
                .filter(old -> !old.getId().equals(saved.getId()) && identityDiffers(old, saved))
                .ifPresent(
                        old ->
                                close(
                                        old,
                                        Status.REVOKED,
                                        "Replaced: the parcel or the owner was stated differently in a new case.",
                                        "SYSTEM"));

        events.publishEvent(
                AdminAlert.about(
                        saved,
                        same.isEmpty()
                                ? "A property waits for verification"
                                : "A property waits for verification: parcel listed twice",
                        property.getTitle()
                                + " was sent for verification."
                                + (same.isEmpty()
                                        ? ""
                                        : " Another listing states the same parcel ("
                                                + same.get(0).getProperty().getTitle()
                                                + ")."),
                        ADMIN_PAGE));
        return toResponse(saved, UserContext.isAdmin());
    }

    // ------------------------------------------------------------------ the reviewers

    @Override
    @Transactional(readOnly = true)
    public Page<PropertyVerificationResponse> adminList(Map<String, String> params) {
        Page<PropertyVerification> page =
                verifications.findAll(
                        TableQuery.where(PropertyVerification.class, params),
                        // The oldest waiting first: the queue is worked by age.
                        TableQuery.page(
                                PropertyVerification.class,
                                params,
                                Sort.by(Sort.Direction.ASC, "submittedAt")));
        return TableQuery.describe(page.map(this::toRow), PropertyVerification.class);
    }

    @Override
    @Transactional(readOnly = true)
    public PropertyVerificationResponse adminGet(UUID id) {
        return toResponse(require(id), true);
    }

    @Override
    @Transactional(readOnly = true)
    public long countWaiting() {
        return verifications.countByStatusIn(EnumSet.of(Status.PENDING, Status.IN_REVIEW));
    }

    @Override
    public PropertyVerificationResponse startReview(UUID id) {
        PropertyVerification v = require(id);
        if (v.getStatus() == Status.IN_REVIEW) return toResponse(v, true);
        requireStatus(v, "be taken into review", Status.PENDING);
        move(v, Status.IN_REVIEW, "Taken into review.");
        return toResponse(verifications.save(v), true);
    }

    @Override
    public PropertyVerificationResponse requestInfo(UUID id, String note) {
        PropertyVerification v = require(id);
        requireStatus(v, "be sent back for more information", Status.PENDING, Status.IN_REVIEW);
        String asked = required(note, "Say what the seller has to add or correct.");
        v.setInfoRequest(asked);
        move(v, Status.NEEDS_INFO, asked);
        PropertyVerification saved = verifications.save(v);
        tellSeller(
                saved,
                "More information is needed to verify your property",
                saved.getProperty().getTitle() + ": " + asked);
        return toResponse(saved, true);
    }

    @Override
    public PropertyVerificationResponse verify(UUID id, VerificationDecisionRequest decision) {
        PropertyVerification v = require(id);
        requireStatus(v, "be verified", Status.PENDING, Status.IN_REVIEW);
        List<PropertyVerificationDocument> docs =
                caseDocuments.findByVerificationIdOrderByCreatedAtAsc(v.getId());
        boolean hasPoa =
                docs.stream()
                        .anyMatch(
                                d ->
                                        DocumentType.fromStored(d.getDocType())
                                                == DocumentType.POWER_OF_ATTORNEY);
        List<String> open = new ArrayList<>();
        if (!Boolean.TRUE.equals(decision.ownerMatch())) open.add("the owner matches the title");
        if (!Boolean.TRUE.equals(decision.parcelMatch())) open.add("the parcel matches the title");
        if (!Boolean.TRUE.equals(decision.encumbranceChecked())) {
            open.add("mortgages, liens and court orders were checked");
        }
        if ((hasPoa || Boolean.TRUE.equals(v.getListedByRepresentative()))
                && !Boolean.TRUE.equals(decision.poaValid())) {
            open.add("the power of attorney is valid");
        }
        if (!open.isEmpty()) {
            throw new BusinessException(
                    "Confirm every point of the checklist first: "
                            + String.join("; ", open)
                            + ". A super admin can verify without it, with a reason.");
        }
        List<String> changed =
                docs.stream()
                        .filter(this::changedSinceSubmitted)
                        .map(d -> d.getDocument().getFileName())
                        .toList();
        if (!changed.isEmpty()) {
            throw new BusinessException(
                    "A file is no longer the one that was sent ("
                            + String.join(", ", changed)
                            + "). Ask the seller to send the case again.");
        }
        if (docs.stream().anyMatch(d -> d.getDocument().getStatus() == DocumentStatus.REJECTED)) {
            throw new BusinessException(
                    "A document of this case was rejected. Ask the seller for a new one, or reject the case.");
        }
        v.setOwnerMatch(true);
        v.setParcelMatch(true);
        v.setEncumbranceChecked(true);
        v.setPoaValid(hasPoa || Boolean.TRUE.equals(v.getListedByRepresentative()) ? true : null);
        v.setManualOverride(false);
        v.setOverrideReason(null);
        v.setConfidenceLevel(
                Boolean.TRUE.equals(v.getDuplicateParcel())
                        ? PropertyVerification.Confidence.MEDIUM
                        : PropertyVerification.Confidence.HIGH);
        // The reviewer who verifies the case verifies the documents it rests on.
        UUID reviewer = UserContext.getCurrentUserIdOrNull();
        for (PropertyVerificationDocument d : docs) {
            PropertyDocument doc = d.getDocument();
            if (doc.getStatus() == DocumentStatus.PENDING) {
                doc.setStatus(DocumentStatus.VERIFIED);
                doc.setReviewedByUserId(reviewer);
                doc.setReviewedAt(LocalDateTime.now());
                documents.save(doc);
            }
        }
        return verified(v, decision, clean(decision.note()));
    }

    @Override
    public PropertyVerificationResponse override(UUID id, VerificationDecisionRequest decision) {
        requireSuperAdmin("verify a property without the checklist");
        PropertyVerification v = require(id);
        if (v.getStatus() == Status.VERIFIED) {
            throw new BusinessException("This property is already verified.");
        }
        if (v.getStatus() == Status.DRAFT) {
            throw new BusinessException("The seller has not sent this case yet.");
        }
        String reason =
                required(
                        decision.note(),
                        "Say why this property is verified without the checklist.");
        v.setManualOverride(true);
        v.setOverrideReason(reason);
        v.setOwnerMatch(decision.ownerMatch());
        v.setParcelMatch(decision.parcelMatch());
        v.setEncumbranceChecked(decision.encumbranceChecked());
        v.setPoaValid(decision.poaValid());
        v.setConfidenceLevel(PropertyVerification.Confidence.LOW);
        return verified(v, decision, "Verified by a super admin's decision: " + reason);
    }

    @Override
    public PropertyVerificationResponse reject(UUID id, String reason) {
        PropertyVerification v = require(id);
        requireStatus(v, "be rejected", Status.PENDING, Status.IN_REVIEW, Status.NEEDS_INFO);
        String why = required(reason, "Say why it is rejected, so the seller can correct it.");
        v.setRejectionReason(why);
        move(v, Status.REJECTED, why);
        PropertyVerification saved = verifications.save(v);
        reflectOnProperty(saved);
        tellSeller(
                saved,
                "Your property was not verified",
                saved.getProperty().getTitle() + ": " + why);
        return toResponse(saved, true);
    }

    @Override
    public PropertyVerificationResponse revoke(UUID id, String reason) {
        requireSuperAdmin("withdraw a verification");
        PropertyVerification v = require(id);
        requireStatus(v, "be withdrawn", Status.VERIFIED);
        String why = required(reason, "Say why the verification is withdrawn.");
        v.setRejectionReason(why);
        close(v, Status.REVOKED, why, null);
        tellSeller(
                v,
                "Your property's verification was withdrawn",
                v.getProperty().getTitle() + ": " + why);
        return toResponse(v, true);
    }

    @Override
    public PropertyVerificationResponse note(UUID id, String internalNotes) {
        PropertyVerification v = require(id);
        v.setInternalNotes(clean(internalNotes));
        return toResponse(verifications.save(v), true);
    }

    // ------------------------------------------------------------------ the platform itself

    @Override
    public int expireDue() {
        List<PropertyVerification> due =
                verifications.findByStatusAndExpiresAtBefore(Status.VERIFIED, LocalDateTime.now());
        for (PropertyVerification v : due) {
            close(v, Status.EXPIRED, "The verification reached its date.", "SYSTEM");
            tellSeller(
                    v,
                    "Your property's verification has expired",
                    v.getProperty().getTitle()
                            + ": send it for verification again to keep the badge.");
        }
        return due.size();
    }

    /** Runs on its own; a failure is logged and tried again at the next run. */
    @Scheduled(
            fixedDelayString = "${app.property-verification.expiry-tick-ms:3600000}",
            initialDelayString = "120000")
    public void expiryTick() {
        try {
            int expired = expireDue();
            if (expired > 0) log.info("{} property verifications expired", expired);
        } catch (RuntimeException e) {
            log.warn("Could not expire property verifications", e);
        }
    }

    /**
     * The listing's address, unit, building or seller changed: a verified case no longer describes
     * what is listed, so it goes back to the reviewers.
     */
    @EventListener
    public void onPropertyIdentityChanged(PropertyIdentityChanged changed) {
        verifications
                .findFirstByPropertyIdAndStatusOrderByCreatedAtDesc(
                        changed.propertyId(), Status.VERIFIED)
                .ifPresent(
                        v -> {
                            Status from = v.getStatus();
                            v.setStatus(Status.PENDING);
                            v.setVerifiedAt(null);
                            v.setExpiresAt(null);
                            v.setSubmittedAt(LocalDateTime.now());
                            PropertyVerification saved = verifications.save(v);
                            audit(
                                    saved,
                                    from,
                                    Status.PENDING,
                                    "The listing was changed ("
                                            + changed.what()
                                            + "): it is verified again.",
                                    null);
                            reflectOnProperty(saved);
                            events.publishEvent(
                                    AdminAlert.about(
                                            saved,
                                            "A verified property was changed",
                                            saved.getProperty().getTitle()
                                                    + " was changed ("
                                                    + changed.what()
                                                    + ") and waits for verification again.",
                                            ADMIN_PAGE));
                        });
    }

    // ------------------------------------------------------------------ helpers

    private PropertyVerificationResponse verified(
            PropertyVerification v, VerificationDecisionRequest decision, String note) {
        int months =
                decision.validMonths() == null
                        ? validMonths
                        : Math.max(1, Math.min(maxValidMonths, decision.validMonths()));
        LocalDateTime now = LocalDateTime.now();
        v.setVerifiedAt(now);
        v.setExpiresAt(now.plusMonths(months));
        v.setVerifiedByUserId(UserContext.getCurrentUserIdOrNull());
        v.setRejectionReason(null);
        v.setInfoRequest(null);
        move(v, Status.VERIFIED, note);
        PropertyVerification saved = verifications.save(v);
        reflectOnProperty(saved);
        tellSeller(
                saved,
                "Your property is verified",
                saved.getProperty().getTitle()
                        + " now shows as verified. The verification holds for "
                        + months
                        + " months.");
        return toResponse(saved, true);
    }

    /** Ends a verified case and takes the badge off the listing. */
    private void close(PropertyVerification v, Status to, String note, String actorRole) {
        Status from = v.getStatus();
        v.setStatus(to);
        verifications.save(v);
        audit(v, from, to, note, null, actorRole);
        reflectOnProperty(v);
    }

    private void move(PropertyVerification v, Status to, String note) {
        Status from = v.getStatus();
        v.setStatus(to);
        audit(v, from, to, note, null);
    }

    /**
     * The listing shows what its newest decided case says: verified with its dates, rejected, or
     * waiting. This is the one place a property becomes verified.
     */
    private void reflectOnProperty(PropertyVerification v) {
        Property p = v.getProperty();
        if (v.getStatus() == Status.VERIFIED) {
            p.setVerificationStatus(Property.VerificationStatus.VERIFIED);
            p.setVerifiedAt(v.getVerifiedAt());
            p.setVerificationExpiresAt(v.getExpiresAt());
        } else {
            p.setVerificationStatus(
                    v.getStatus() == Status.REJECTED
                            ? Property.VerificationStatus.REJECTED
                            : Property.VerificationStatus.PENDING);
            p.setVerifiedAt(null);
            p.setVerificationExpiresAt(null);
        }
        properties.save(p);
    }

    /** Asks the first source that covers the place; whatever fails falls back to the reviewers. */
    private CheckResult askProvider(PropertyVerification v) {
        for (PropertyVerificationProvider provider : providers) {
            if (!provider.supports(v.getJurisdictionCode())) continue;
            try {
                CheckResult result = provider.verify(v);
                v.setProviderCode(provider.providerCode());
                v.setMethod(provider.method());
                if (result != null) return result;
            } catch (RuntimeException e) {
                log.warn(
                        "Verification source {} failed for case {}: {}",
                        provider.providerCode(),
                        v.getId(),
                        e.getMessage());
            }
        }
        v.setProviderCode(ManualAdminVerificationProvider.CODE);
        v.setMethod(PropertyVerification.Method.MANUAL);
        return CheckResult.manual(null);
    }

    private List<PropertyVerification> sameParcel(PropertyVerification v) {
        if (v.getParcelKey() == null || v.getJurisdictionCode() == null) return List.of();
        return verifications.findSameParcel(
                v.getJurisdictionCode(),
                v.getParcelKey(),
                v.getUnitNumber() == null ? "" : v.getUnitNumber(),
                v.getProperty().getId(),
                CLAIMING);
    }

    private static boolean identityDiffers(PropertyVerification a, PropertyVerification b) {
        return !Objects.equals(a.getParcelKey(), b.getParcelKey())
                || !Objects.equals(a.getJurisdictionCode(), b.getJurisdictionCode())
                || !Objects.equals(a.getUnitNumber(), b.getUnitNumber())
                || !Objects.equals(key(a.getOwnerName()), key(b.getOwnerName()));
    }

    /** What is still needed before the case can be sent. */
    private static List<String> missing(PropertyVerification v, List<PropertyDocument> docs) {
        List<String> missing = new ArrayList<>();
        if (v.getParcelUpic() == null) missing.add("Write the parcel number from the title deed.");
        if (v.getOwnerName() == null) missing.add("Write the owner's name as on the title deed.");
        if (v.getSubCity() == null) missing.add("Write the sub-city or town.");
        List<DocumentType> types =
                docs.stream().map(d -> DocumentType.fromStored(d.getDocumentType())).toList();
        if (types.stream().noneMatch(DocumentType::provesTitle)) {
            missing.add("Upload the title deed, the land lease contract or the master title.");
        }
        if (Boolean.TRUE.equals(v.getListedByRepresentative())
                && !types.contains(DocumentType.POWER_OF_ATTORNEY)) {
            missing.add("Upload the power of attorney.");
        }
        return missing;
    }

    private boolean changedSinceSubmitted(PropertyVerificationDocument d) {
        String sent = d.getSha256Hash();
        if (sent == null) return false;
        PropertyDocument doc = d.getDocument();
        if (!sent.equals(doc.getSha256())) return true;
        try (InputStream in =
                new DigestInputStream(
                        Files.newInputStream(storage.resolveUploadPath(doc.getFileUrl())),
                        MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(java.io.OutputStream.nullOutputStream());
            String now =
                    HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
            return !sent.equals(now);
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
            // A file that cannot be read cannot be vouched for.
            log.warn("Could not read document {} to check it: {}", doc.getId(), e.getMessage());
            return true;
        }
    }

    private void audit(
            PropertyVerification v, Status from, Status to, String notes, String payloadRef) {
        audit(v, from, to, notes, payloadRef, null);
    }

    private void audit(
            PropertyVerification v,
            Status from,
            Status to,
            String notes,
            String payloadRef,
            String actorRole) {
        String role =
                actorRole != null
                        ? actorRole
                        : UserContext.getCurrentUserIdOrNull() == null
                                ? "SYSTEM"
                                : UserContext.isSuperAdmin()
                                        ? "SUPER_ADMIN"
                                        : UserContext.isAdmin() ? "ADMIN" : "SELLER";
        auditLogs.save(
                PropertyVerificationAuditLog.builder()
                        .verificationId(v.getId())
                        .fromStatus(from)
                        .toStatus(to)
                        .actorId(
                                "SYSTEM".equals(role) ? null : UserContext.getCurrentUserIdOrNull())
                        .actorRole(role)
                        .providerPayloadRef(payloadRef)
                        .notes(notes)
                        .build());
        log.info(
                "Property verification {} of property {}: {} -> {} by {}",
                v.getId(),
                v.getProperty().getId(),
                from,
                to,
                role);
    }

    /** A line in the seller's bell. A failure to write it never undoes the decision. */
    private void tellSeller(PropertyVerification v, String title, String message) {
        if (v.getSubmittedByUserId() == null) return;
        try {
            notifications.save(
                    Notification.builder()
                            .userId(v.getSubmittedByUserId())
                            .title(title)
                            .message(message)
                            .type(Notification.NotificationType.PROPERTY_VERIFICATION)
                            .status(Notification.NotificationStatus.SENT)
                            .actionUrl("/workspace/properties/" + v.getProperty().getId())
                            .actorUserId(UserContext.getCurrentUserIdOrNull())
                            .targetType("PropertyVerification")
                            .targetId(v.getId())
                            .build());
        } catch (RuntimeException e) {
            log.warn("Could not notify the seller of verification {}", v.getId(), e);
        }
    }

    private PropertyVerification require(UUID id) {
        return verifications
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PropertyVerification", id));
    }

    private static void requireStatus(PropertyVerification v, String what, Status... allowed) {
        if (!Arrays.asList(allowed).contains(v.getStatus())) {
            throw new BusinessException(
                    "This case cannot "
                            + what
                            + " now: it is "
                            + v.getStatus().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                            + ".");
        }
    }

    private static void requireSuperAdmin(String what) {
        if (!UserContext.isSuperAdmin()) {
            throw new ForbiddenOperationException("Only a super admin can " + what + ".");
        }
    }

    private static String required(String value, String message) {
        String v = clean(value);
        if (v == null) throw new BusinessException(message);
        return v;
    }

    private static String clean(String value) {
        if (value == null) return null;
        String v = value.trim();
        return v.isEmpty() ? null : v;
    }

    /** Letters and digits in upper case: "aa/bole-01 23" and "AA BOLE 0123" are one number. */
    static String key(String value) {
        if (value == null) return null;
        String k = value.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
        return k.isEmpty() ? null : k;
    }

    /** ET-ADDIS-ABABA-BOLE from the listing's city and the sub-city the seller wrote. */
    static String jurisdiction(String city, String subCity) {
        StringBuilder code = new StringBuilder("ET");
        for (String part : new String[] {city, subCity}) {
            if (part == null || part.isBlank()) continue;
            String p =
                    part.trim()
                            .toUpperCase(Locale.ROOT)
                            .replaceAll("[^\\p{L}\\p{N}]+", "-")
                            .replaceAll("^-|-$", "");
            if (!p.isEmpty()) code.append('-').append(p);
        }
        return code.toString();
    }

    private String nameOf(UUID userId) {
        if (userId == null) return null;
        return users.findById(userId)
                .map(
                        u -> {
                            String name =
                                    ((u.getFirstName() == null ? "" : u.getFirstName())
                                                    + " "
                                                    + (u.getLastName() == null
                                                            ? ""
                                                            : u.getLastName()))
                                            .trim();
                            return name.isEmpty() ? u.getEmail() : name;
                        })
                .orElse(null);
    }

    /** A row of the reviewers' queue: the case without its documents and history. */
    private PropertyVerificationResponse toRow(PropertyVerification v) {
        return base(v, true).build();
    }

    private PropertyVerificationResponse.PropertyVerificationResponseBuilder base(
            PropertyVerification v, boolean reviewer) {
        Property p = v.getProperty();
        Organization company =
                p.getRealEstateCompanyId() == null
                        ? null
                        : organizations.findById(p.getRealEstateCompanyId()).orElse(null);
        var b =
                PropertyVerificationResponse.builder()
                        .id(v.getId())
                        .propertyId(p.getId())
                        .propertyTitle(p.getTitle())
                        .propertyCity(p.getCity())
                        .status(v.getStatus())
                        .method(v.getMethod())
                        .providerCode(v.getProviderCode())
                        .confidenceLevel(v.getConfidenceLevel())
                        .jurisdictionCode(v.getJurisdictionCode())
                        .subCity(v.getSubCity())
                        .woreda(v.getWoreda())
                        .houseNumber(v.getHouseNumber())
                        .parcelUpic(v.getParcelUpic())
                        .unitNumber(v.getUnitNumber())
                        .titleDeedRef(v.getTitleDeedRef())
                        .ownerName(v.getOwnerName())
                        .ownerFaydaNumber(v.getOwnerFaydaNumber())
                        .listedByRepresentative(v.getListedByRepresentative())
                        // Every listing belongs to a company. One it lists for its owner (an agent,
                        // a
                        // broker) is a person's property: Fayda applies. Its own is checked by its
                        // TIN.
                        .sellerKind(
                                company != null
                                                && !Boolean.TRUE.equals(
                                                        v.getListedByRepresentative())
                                        ? "COMPANY"
                                        : "INDIVIDUAL")
                        .companyId(company != null ? company.getId() : null)
                        .companyName(company != null ? company.getName() : null)
                        .infoRequest(v.getInfoRequest())
                        .rejectionReason(v.getRejectionReason())
                        .manualOverride(v.getManualOverride())
                        .duplicateParcel(v.getDuplicateParcel())
                        .submittedAt(v.getSubmittedAt())
                        .verifiedAt(v.getVerifiedAt())
                        .expiresAt(v.getExpiresAt())
                        .createdAt(v.getCreatedAt())
                        .editable(v.getStatus().editable());
        if (reviewer) {
            b.companyTin(company != null ? company.getTinNumber() : null)
                    .companyVerificationLevel(
                            company != null ? company.getVerificationLevel().name() : null)
                    .overrideReason(v.getOverrideReason())
                    .internalNotes(v.getInternalNotes())
                    .ownerMatch(v.getOwnerMatch())
                    .parcelMatch(v.getParcelMatch())
                    .encumbranceChecked(v.getEncumbranceChecked())
                    .poaValid(v.getPoaValid());
        }
        return b;
    }

    private PropertyVerificationResponse toResponse(PropertyVerification v, boolean reviewer) {
        var b = base(v, reviewer);
        List<PropertyDocument> listed =
                documents.findByPropertyIdOrderByCreatedAtAsc(v.getProperty().getId());
        List<CaseDocument> docs;
        if (v.getId() != null && !v.getStatus().editable()) {
            // A sent case shows the documents it was sent with.
            docs =
                    caseDocuments.findByVerificationIdOrderByCreatedAtAsc(v.getId()).stream()
                            .map(
                                    d ->
                                            new CaseDocument(
                                                    PropertyDocumentServiceImpl.toResponse(
                                                            d.getDocument()),
                                                    reviewer && changedSinceSubmitted(d)))
                            .toList();
        } else {
            docs =
                    listed.stream()
                            .map(
                                    d ->
                                            new CaseDocument(
                                                    PropertyDocumentServiceImpl.toResponse(d),
                                                    false))
                            .toList();
        }
        b.documents(docs)
                .missing(
                        v.getStatus().editable()
                                ? missing(
                                        v,
                                        listed.stream()
                                                .filter(
                                                        d ->
                                                                d.getStatus()
                                                                        != DocumentStatus.REJECTED)
                                                .toList())
                                : List.of())
                .documentTypes(
                        Arrays.stream(DocumentType.values())
                                .map(t -> new DocumentKind(t.name(), t.label(), t.shownToBuyers()))
                                .toList());
        if (reviewer && v.getId() != null) {
            b.submittedByName(nameOf(v.getSubmittedByUserId()))
                    .verifiedByName(nameOf(v.getVerifiedByUserId()))
                    .sameParcel(
                            sameParcel(v).stream()
                                    .map(
                                            o ->
                                                    new SameParcel(
                                                            o.getId(),
                                                            o.getProperty().getId(),
                                                            o.getProperty().getTitle(),
                                                            o.getStatus()))
                                    .toList())
                    .auditLog(
                            auditLogs.findByVerificationIdOrderByCreatedAtAsc(v.getId()).stream()
                                    .map(
                                            a ->
                                                    new AuditEntry(
                                                            a.getFromStatus(),
                                                            a.getToStatus(),
                                                            nameOf(a.getActorId()),
                                                            a.getActorRole(),
                                                            a.getNotes(),
                                                            a.getCreatedAt()))
                                    .toList());
        }
        return b.build();
    }
}
