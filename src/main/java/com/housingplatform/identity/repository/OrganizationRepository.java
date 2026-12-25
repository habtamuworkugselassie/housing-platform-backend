package com.housingplatform.identity.repository;

import com.housingplatform.identity.domain.Organization;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OrganizationRepository extends JpaRepository<Organization, UUID> {
    Optional<Organization> findByRegistrationNumber(String registrationNumber);

    Optional<Organization> findBySlug(String slug);

    boolean existsByTinNumberAndIdNot(String tinNumber, UUID id);

    @Query(
            "SELECT o FROM Organization o WHERE LOWER(o.contact.email) = LOWER(:email) ORDER BY"
                    + " o.createdAt DESC")
    List<Organization> findByContactEmail(@Param("email") String email);

    List<Organization> findByNameIgnoreCase(String name);

    @Query(
            "SELECT DISTINCT o FROM Organization o JOIN o.contact c JOIN c.phones p WHERE p.number LIKE"
                    + " CONCAT('%', :tail) AND o.status IN :statuses ORDER BY o.createdAt DESC")
    List<Organization> findByPhoneTail(
            @Param("tail") String tail,
            @Param("statuses") Collection<Organization.OrganizationStatus> statuses);

    /** Public lookup for the reservation and lead forms: name match, limited statuses. */
    @Query(
            "SELECT o FROM Organization o WHERE LOWER(o.name) LIKE LOWER(CONCAT('%', :q, '%')) AND"
                    + " o.status IN :statuses ORDER BY o.name ASC")
    List<Organization> lookupByName(
            @Param("q") String q,
            @Param("statuses") Collection<Organization.OrganizationStatus> statuses,
            org.springframework.data.domain.Pageable pageable);

    List<Organization> findByType(Organization.OrganizationType type);

    List<Organization> findByStatus(Organization.OrganizationStatus status);

    List<Organization> findByTypeAndStatus(
            Organization.OrganizationType type, Organization.OrganizationStatus status);

    @Query(
            "SELECT DISTINCT o FROM Organization o LEFT JOIN FETCH o.contact c "
                    + "WHERE o.type = :type AND o.status = :status")
    List<Organization> findByTypeAndStatusWithContact(
            @Param("type") Organization.OrganizationType type,
            @Param("status") Organization.OrganizationStatus status);

    @Query(
            "SELECT DISTINCT o FROM Organization o LEFT JOIN FETCH o.contact c "
                    + "WHERE o.status = :status AND o.type IN :types")
    List<Organization> findByStatusAndTypeInWithContact(
            @Param("status") Organization.OrganizationStatus status,
            @Param("types") List<Organization.OrganizationType> types);

    @Query("SELECT DISTINCT o FROM Organization o LEFT JOIN FETCH o.contact c WHERE o.id IN :ids")
    List<Organization> findAllByIdInWithContact(@Param("ids") Collection<UUID> ids);

    @Query(
            "SELECT DISTINCT o FROM Organization o LEFT JOIN o.contact c WHERE "
                    + "LOWER(o.name) LIKE LOWER(CONCAT('%', :search, '%')) OR "
                    + "(c IS NOT NULL AND LOWER(c.email) LIKE LOWER(CONCAT('%', :search, '%'))) OR "
                    + "LOWER(o.registrationNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR "
                    + "LOWER(o.city) LIKE LOWER(CONCAT('%', :search, '%'))")
    List<Organization> searchOrganizations(@Param("search") String search);

    @Query(
            "SELECT DISTINCT o FROM Organization o LEFT JOIN FETCH o.supplierSubcategories WHERE o.id = :id")
    java.util.Optional<Organization> findByIdWithSupplierSubcategories(@Param("id") UUID id);

    @Query(
            "SELECT DISTINCT o FROM Organization o LEFT JOIN FETCH o.supplierSubcategories WHERE o.status = :status")
    List<Organization> findByStatusWithSupplierSubcategories(
            @Param("status") Organization.OrganizationStatus status);

    @Query(
            "SELECT COUNT(o) FROM Organization o JOIN o.supplierSubcategories s WHERE s.id = :subcategoryId")
    long countOrganizationsUsingSubcategory(@Param("subcategoryId") UUID subcategoryId);
}
