package com.housingplatform.property.domain;

import com.housingplatform.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * One 360-degree panorama of a property's or a building's virtual tour (one per room or space). The
 * image is an equirectangular photo stored in the uploads folder; {@link #imageUrl} is its public
 * path.
 */
@Entity
@Table(name = "property_tour_scenes")
@Getter
@Setter
@NoArgsConstructor
@SuperBuilder
public class PropertyTourScene extends BaseEntity {

    public static final int TITLE_MAX_LENGTH = 80;

    /** The property this scene is of; null for a scene of a building. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Property property;

    /** The building this scene is of; null for a scene of a property. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "building_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Building building;

    @Column(nullable = false, length = TITLE_MAX_LENGTH)
    private String title;

    @Column(name = "image_url", nullable = false, length = 500)
    private String imageUrl;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "initial_yaw")
    private Double initialYaw;
}
