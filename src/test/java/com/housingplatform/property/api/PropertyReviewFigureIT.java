package com.housingplatform.property.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.domain.User;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.property.domain.Property;
import com.housingplatform.property.dto.ReviewDto;
import com.housingplatform.property.repository.PropertyRepository;
import com.housingplatform.property.service.PropertyService;
import com.housingplatform.property.service.ReviewService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A property's answer is kept for a while, and it carries the rating and the number of reviews: a
 * review that is written, changed or removed must show in the next read, not ten minutes later.
 */
class PropertyReviewFigureIT extends BaseIntegrationTest {

    @Autowired PropertyService propertyService;
    @Autowired ReviewService reviewService;
    @Autowired OrganizationRepository organizations;
    @Autowired UserRepository users;
    @Autowired PropertyRepository properties;

    @Test
    void aReviewShowsInTheNextReadOfTheProperty() {
        Organization company =
                organizations.saveAndFlush(
                        Organization.builder()
                                .name("Review Co " + System.nanoTime())
                                .type(Organization.OrganizationType.REAL_ESTATE_COMPANY)
                                .status(Organization.OrganizationStatus.APPROVED)
                                .build());
        User reader =
                users.saveAndFlush(
                        User.builder()
                                .email("review-" + UUID.randomUUID() + "@example.com")
                                .passwordHash("x")
                                .firstName("Review")
                                .lastName("Reader")
                                .status(User.UserStatus.ACTIVE)
                                .build());
        UUID id =
                properties
                        .saveAndFlush(
                                Property.builder()
                                        .title("Bole apartment")
                                        .address("Bole Road")
                                        .city("Addis Ababa")
                                        .country("Ethiopia")
                                        .type(Property.PropertyType.APARTMENT)
                                        .status(Property.PropertyStatus.AVAILABLE)
                                        .verificationStatus(Property.VerificationStatus.VERIFIED)
                                        .constructionStatus(
                                                Property.ConstructionStatus.READY_TO_MOVE)
                                        .category(Property.PropertyCategory.FOR_SALE)
                                        .priceETB(BigDecimal.valueOf(5_000_000))
                                        .realEstateCompanyId(company.getId())
                                        .build())
                        .getId();

        assertThat(propertyService.getPropertyById(id).getReviewCount()).isZero();

        ReviewDto written =
                reviewService.createReview(
                        id, ReviewDto.builder().userId(reader.getId()).rating(4).build());
        assertThat(propertyService.getPropertyById(id).getReviewCount()).isEqualTo(1);
        assertThat(propertyService.getPropertyById(id).getAverageRating()).isEqualTo(4.0);

        reviewService.updatePropertyReview(
                id, written.getId(), reader.getId(), ReviewDto.builder().rating(2).build());
        assertThat(propertyService.getPropertyById(id).getAverageRating()).isEqualTo(2.0);

        reviewService.deletePropertyReview(id, written.getId(), reader.getId());
        assertThat(propertyService.getPropertyById(id).getReviewCount()).isZero();
    }
}
