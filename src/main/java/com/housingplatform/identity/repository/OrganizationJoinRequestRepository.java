package com.housingplatform.identity.repository;

import com.housingplatform.identity.domain.OrganizationJoinRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrganizationJoinRequestRepository
        extends JpaRepository<OrganizationJoinRequest, UUID> {

    @Query(
            "SELECT (COUNT(r) > 0) FROM OrganizationJoinRequest r WHERE r.user.id = :userId"
                    + " AND r.status = :status")
    boolean existsByUserIdAndStatus(
            @Param("userId") UUID userId, @Param("status") OrganizationJoinRequest.Status status);

    @Query(
            "SELECT (COUNT(r) > 0) FROM OrganizationJoinRequest r WHERE r.user.id = :userId"
                    + " AND r.organization.id = :orgId AND r.status = :status")
    boolean existsForUserAndOrganizationWithStatus(
            @Param("userId") UUID userId,
            @Param("orgId") UUID orgId,
            @Param("status") OrganizationJoinRequest.Status status);

    @Query(
            "SELECT r FROM OrganizationJoinRequest r WHERE r.user.id = :userId"
                    + " AND r.status = :status")
    Optional<OrganizationJoinRequest> findByUserIdAndStatus(
            @Param("userId") UUID userId, @Param("status") OrganizationJoinRequest.Status status);

    @Query(
            "SELECT r FROM OrganizationJoinRequest r WHERE r.organization.id = :orgId"
                    + " AND r.status = :status ORDER BY r.createdAt ASC")
    List<OrganizationJoinRequest> findByOrganizationIdAndStatus(
            @Param("orgId") UUID orgId, @Param("status") OrganizationJoinRequest.Status status);

    @Query(
            "SELECT r FROM OrganizationJoinRequest r WHERE r.organization.id = :orgId"
                    + " ORDER BY r.createdAt DESC")
    List<OrganizationJoinRequest> findByOrganizationId(@Param("orgId") UUID orgId);

    @Query(
            "SELECT r FROM OrganizationJoinRequest r JOIN FETCH r.user JOIN FETCH r.organization"
                    + " WHERE r.status = :status ORDER BY r.createdAt DESC")
    List<OrganizationJoinRequest> findByStatusWithDetails(
            @Param("status") OrganizationJoinRequest.Status status);
}
