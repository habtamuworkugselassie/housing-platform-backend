package com.housingplatform.property;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.media.service.MediaStorageService;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.domain.PropertyDocument;
import com.housingplatform.property.domain.PropertyDocument.DocumentType;
import com.housingplatform.property.domain.PropertyVerification.Status;
import com.housingplatform.property.dto.DocumentUpload;
import com.housingplatform.property.dto.PropertyIdentityChanged;
import com.housingplatform.property.dto.PropertyVerificationRequest;
import com.housingplatform.property.dto.PropertyVerificationResponse;
import com.housingplatform.property.dto.VerificationDecisionRequest;
import com.housingplatform.property.repository.PropertyDocumentRepository;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.property.repository.PropertyVerificationRepository;
import com.housingplatform.property.service.PropertyDocumentService;
import com.housingplatform.property.service.PropertyVerificationService;
import com.housingplatform.shared.dto.AdminAlert;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.shared.exception.ForbiddenOperationException;
import com.housingplatform.shared.security.PortalScope;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * A property's verification from the seller's statement to the reviewers' decision: what must be
 * there before it is sent, who may decide what, what the listing shows afterwards, and what takes
 * the badge away again.
 */
@RecordApplicationEvents
class PropertyVerificationIT extends BaseIntegrationTest {

    @Autowired PropertyVerificationService service;
    @Autowired PropertyDocumentService documentService;
    @Autowired PropertyRepository properties;
    @Autowired PropertyDocumentRepository documents;
    @Autowired PropertyVerificationRepository verifications;
    @Autowired UserRepository users;
    @Autowired OrganizationRepository organizations;
    @Autowired MediaStorageService storage;
    @Autowired ApplicationEventPublisher publisher;
    @Autowired EntityManager em;
    @Autowired ApplicationEvents published;

    private final List<String> files = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        files.forEach(
                url -> {
                    try {
                        storage.deleteByUrl(url);
                    } catch (RuntimeException ignored) {
                        // the test's own file; nothing depends on it
                    }
                });
    }

    private void signIn(String... scopes) {
        User u =
                users.saveAndFlush(
                        User.builder()
                                .email("verif-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Review")
                                .lastName("Er")
                                .status(User.UserStatus.ACTIVE)
                                .emailVerified(true)
                                .roles(new HashSet<>(Set.of(User.UserRole.ADMIN)))
                                .build());
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject(u.getId().toString())
                        .claim("scope", String.join(" ", scopes))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(600))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private Property property(String title) {
        // Production refuses a property with no company (real_estate_company_id NOT NULL).
        Organization company =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Verif Homes " + System.nanoTime())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .tinNumber("0012345678")
                                .build());
        return properties.saveAndFlush(
                Property.builder()
                        .realEstateCompanyId(company.getId())
                        .title(title)
                        .address("Bole road")
                        .city("Addis Ababa")
                        .country("Ethiopia")
                        .type(Property.PropertyType.SHOP)
                        .status(Property.PropertyStatus.AVAILABLE)
                        .verificationStatus(Property.VerificationStatus.PENDING)
                        .constructionStatus(Property.ConstructionStatus.COMPLETED)
                        .category(Property.PropertyCategory.FOR_SALE)
                        .priceETB(new BigDecimal("3000000"))
                        .area(80.0)
                        .build());
    }

    private void upload(Property p, DocumentType type) {
        documentService.upload(
                p.getId(),
                new MockMultipartFile(
                        "file",
                        type.name() + ".pdf",
                        "application/pdf",
                        ("%PDF-1.4 " + type + UUID.randomUUID()).getBytes()),
                new DocumentUpload(type, "AA/1234", "Addis Ababa Land Admin", null, null));
        documents.flush();
        documents
                .findByPropertyIdOrderByCreatedAtAsc(p.getId())
                .forEach(d -> files.add(d.getFileUrl()));
    }

    private static PropertyVerificationRequest details(String parcel, boolean representative) {
        return new PropertyVerificationRequest(
                "Bole",
                "03",
                "H-221",
                parcel,
                "A-101",
                "TD-77",
                "Abebe Kebede",
                null,
                representative);
    }

    private static VerificationDecisionRequest checklist(boolean all) {
        return new VerificationDecisionRequest(
                "Checked at the sub-city office.", true, true, all, null, 6);
    }

    private PropertyVerificationResponse sent(Property p, String parcel) {
        upload(p, DocumentType.TITLE_DEED);
        service.save(p.getId(), details(parcel, false));
        return service.submit(p.getId());
    }

    @Test
    void aCaseIsNotSentWithoutTheParcelTheOwnerAndATitleDocument() {
        signIn(PortalScope.ADMIN);
        Property p = property("Shop without papers");

        PropertyVerificationResponse empty = service.current(p.getId());
        assertThat(empty.getId()).isNull();
        assertThat(empty.getStatus()).isEqualTo(Status.DRAFT);
        assertThat(empty.getDocumentTypes()).extracting("value").contains("TITLE_DEED", "OWNER_ID");

        // The Fayda number is optional: the case is saved and can be sent without it.
        PropertyVerificationResponse draft = service.save(p.getId(), details("AA/BOLE/001", true));
        assertThat(draft.getMissing()).hasSize(2); // a title document, the power of attorney
        assertThat(draft.getJurisdictionCode()).isEqualTo("ET-ADDIS-ABABA-BOLE");
        assertThatThrownBy(() -> service.submit(p.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("title deed")
                .hasMessageContaining("power of attorney");

        upload(p, DocumentType.TITLE_DEED);
        upload(p, DocumentType.POWER_OF_ATTORNEY);
        PropertyVerificationResponse pending = service.submit(p.getId());
        assertThat(pending.getStatus()).isEqualTo(Status.PENDING);
        assertThat(pending.getDocuments()).hasSize(2);
        // Sent twice: it stands as it is.
        assertThat(service.submit(p.getId()).getId()).isEqualTo(pending.getId());
        assertThat(
                        published.stream(AdminAlert.class)
                                .filter(a -> "PropertyVerification".equals(a.targetType())))
                .singleElement()
                .satisfies(
                        a -> {
                            assertThat(a.actionPath()).isEqualTo("/admin/property-verifications");
                            assertThat(a.targetType()).isEqualTo("PropertyVerification");
                            assertThat(a.targetId()).isEqualTo(pending.getId());
                        });
        // While it is reviewed the seller cannot change it.
        assertThatThrownBy(() -> service.save(p.getId(), details("AA/BOLE/002", false)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void aReviewerVerifiesOnTheChecklistAndTheListingShowsItWithItsDates() {
        signIn(PortalScope.ADMIN);
        Property p = property("Shop on Bole road");
        UUID id = sent(p, "AA/BOLE/010").getId();

        assertThat(service.countWaiting()).isGreaterThanOrEqualTo(1);
        assertThat(service.startReview(id).getStatus()).isEqualTo(Status.IN_REVIEW);
        // A point of the checklist is open: no verification, and an admin cannot go around it.
        assertThatThrownBy(() -> service.verify(id, checklist(false)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("mortgages");
        assertThatThrownBy(() -> service.override(id, checklist(false)))
                .isInstanceOf(ForbiddenOperationException.class);

        PropertyVerificationResponse verified = service.verify(id, checklist(true));
        assertThat(verified.getStatus()).isEqualTo(Status.VERIFIED);
        assertThat(verified.getManualOverride()).isFalse();
        assertThat(verified.getExpiresAt()).isAfter(LocalDateTime.now().plusMonths(5));
        assertThat(verified.getAuditLog())
                .extracting("toStatus")
                .containsExactly(Status.DRAFT, Status.PENDING, Status.IN_REVIEW, Status.VERIFIED);

        em.flush();
        em.clear();
        Property shown = properties.findById(p.getId()).orElseThrow();
        assertThat(shown.getVerificationStatus()).isEqualTo(Property.VerificationStatus.VERIFIED);
        assertThat(shown.getVerifiedAt()).isNotNull();
        assertThat(shown.getVerificationExpiresAt()).isNotNull();
        // The documents the case rests on are verified with it.
        assertThat(documents.findByPropertyIdOrderByCreatedAtAsc(p.getId()))
                .allMatch(d -> d.getStatus() == PropertyDocument.DocumentStatus.VERIFIED);

        // The listing's address is changed: it is verified again and the badge is off meanwhile.
        publisher.publishEvent(new PropertyIdentityChanged(p.getId(), "address"));
        em.flush();
        em.clear();
        assertThat(verifications.findById(id).orElseThrow().getStatus()).isEqualTo(Status.PENDING);
        assertThat(properties.findById(p.getId()).orElseThrow().getVerificationStatus())
                .isEqualTo(Property.VerificationStatus.PENDING);
    }

    @Test
    void theSameParcelOnASecondListingIsFlaggedForTheReviewers() {
        signIn(PortalScope.ADMIN);
        Property first = property("First listing");
        Property second = property("Second listing");
        sent(first, "AA/BOLE/777");

        // Typed another way, it is still the same parcel and unit.
        PropertyVerificationResponse twice = sent(second, "aa bole-777");
        assertThat(twice.getDuplicateParcel()).isTrue();
        assertThat(service.adminGet(twice.getId()).getSameParcel())
                .singleElement()
                .satisfies(o -> assertThat(o.propertyId()).isEqualTo(first.getId()));
        assertThat(published.stream(AdminAlert.class).map(AdminAlert::title))
                .anyMatch(t -> t.contains("parcel listed twice"));
    }

    @Test
    void onlyASuperAdminOverridesAndRevokesAndBothNeedAReason() {
        signIn(PortalScope.ADMIN, PortalScope.SUPER_ADMIN);
        Property p = property("Legacy record");
        UUID id = sent(p, "AA/BOLE/050").getId();

        assertThatThrownBy(
                        () ->
                                service.override(
                                        id,
                                        new VerificationDecisionRequest(
                                                " ", null, null, null, null, null)))
                .isInstanceOf(BusinessException.class);
        PropertyVerificationResponse verified =
                service.override(
                        id,
                        new VerificationDecisionRequest(
                                "The sub-city record is on paper only; confirmed by letter.",
                                true,
                                true,
                                null,
                                null,
                                null));
        assertThat(verified.getStatus()).isEqualTo(Status.VERIFIED);
        assertThat(verified.getManualOverride()).isTrue();
        assertThat(verified.getOverrideReason()).contains("paper only");

        assertThatThrownBy(() -> service.revoke(id, null)).isInstanceOf(BusinessException.class);
        assertThat(service.revoke(id, "A court order was shown.").getStatus())
                .isEqualTo(Status.REVOKED);
        em.flush();
        em.clear();
        Property shown = properties.findById(p.getId()).orElseThrow();
        assertThat(shown.getVerificationStatus()).isEqualTo(Property.VerificationStatus.PENDING);
        assertThat(shown.getVerifiedAt()).isNull();
    }

    @Test
    void moreInformationRejectionAndExpiryMoveTheCaseAndTheListing() {
        signIn(PortalScope.ADMIN);
        Property p = property("Needs a clearer deed");
        UUID id = sent(p, "AA/BOLE/090").getId();

        assertThatThrownBy(() -> service.requestInfo(id, "")).isInstanceOf(BusinessException.class);
        PropertyVerificationResponse asked =
                service.requestInfo(id, "The deed's seal is not readable.");
        assertThat(asked.getStatus()).isEqualTo(Status.NEEDS_INFO);
        // The seller answers and sends it again.
        PropertyVerificationResponse again = service.submit(p.getId());
        assertThat(again.getId()).isEqualTo(id);
        assertThat(again.getStatus()).isEqualTo(Status.PENDING);

        service.verify(id, checklist(true));
        var v = verifications.findById(id).orElseThrow();
        v.setExpiresAt(LocalDateTime.now().minusDays(1));
        verifications.saveAndFlush(v);
        assertThat(service.expireDue()).isGreaterThanOrEqualTo(1);
        assertThat(verifications.findById(id).orElseThrow().getStatus()).isEqualTo(Status.EXPIRED);
        assertThat(properties.findById(p.getId()).orElseThrow().getVerificationStatus())
                .isEqualTo(Property.VerificationStatus.PENDING);

        // A closed case is not reopened: changing the details starts a new one, which can be
        // rejected with a reason.
        PropertyVerificationResponse next = service.save(p.getId(), details("AA/BOLE/090", false));
        assertThat(next.getId()).isNotEqualTo(id);
        UUID nextId = service.submit(p.getId()).getId();
        assertThatThrownBy(() -> service.reject(nextId, null))
                .isInstanceOf(BusinessException.class);
        assertThat(service.reject(nextId, "The owner's name differs from the deed.").getStatus())
                .isEqualTo(Status.REJECTED);
        assertThat(properties.findById(p.getId()).orElseThrow().getVerificationStatus())
                .isEqualTo(Property.VerificationStatus.REJECTED);
    }

    @Test
    void aFileChangedAfterItWasSentStopsTheVerification() throws Exception {
        signIn(PortalScope.ADMIN);
        Property p = property("Swapped deed");
        UUID id = sent(p, "AA/BOLE/120").getId();

        PropertyDocument deed = documents.findByPropertyIdOrderByCreatedAtAsc(p.getId()).get(0);
        Files.writeString(storage.resolveUploadPath(deed.getFileUrl()), "another file");

        assertThat(service.adminGet(id).getDocuments())
                .singleElement()
                .satisfies(d -> assertThat(d.changedSinceSubmitted()).isTrue());
        assertThatThrownBy(() -> service.verify(id, checklist(true)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("no longer the one that was sent");
    }

    @Test
    void aBuyerNeverGetsTheOwnersIdOrThePowerOfAttorney() {
        signIn(PortalScope.ADMIN);
        Property p = property("With identity papers");
        upload(p, DocumentType.OWNER_ID);
        upload(p, DocumentType.POWER_OF_ATTORNEY);
        UUID id = sent(p, "AA/BOLE/300").getId();
        service.verify(id, new VerificationDecisionRequest(null, true, true, true, true, null));

        assertThat(documentService.verified(p.getId()))
                .extracting("documentType")
                .containsExactly(DocumentType.TITLE_DEED);
        UUID ownerId =
                documents.findByPropertyIdOrderByCreatedAtAsc(p.getId()).stream()
                        .filter(d -> d.getDocumentType().equals("OWNER_ID"))
                        .findFirst()
                        .orElseThrow()
                        .getId();
        assertThatThrownBy(() -> documentService.verifiedFile(p.getId(), ownerId))
                .isInstanceOf(com.housingplatform.shared.exception.ResourceNotFoundException.class);
    }
}
